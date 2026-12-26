# Plan: Local Observability with Micrometer, Prometheus, and Grafana

## 1. Goal

Add end-to-end local observability to the URL shortener:

- Expose application and runtime metrics from the Java API via Micrometer.
- Scrape them with Prometheus.
- Visualize traffic, failures, latency, cache effectiveness, and database
  failures in Grafana.
- Provide a repeatable script that generates realistic API traffic so the
  dashboards have data immediately.

The HTTP API contract, error envelope, and current runtime behavior must not
change.

## 2. Scope

In scope:

- Overall HTTP request totals, success counts, and failure counts.
- Per-route HTTP request metrics.
- HTTP latency histograms for p90, p95, and p99.
- Failure metrics carrying the API error code, entity, and reason.
- Cache hit and cache miss metrics.
- Cache operation failure metrics (Redis outage / errors).
- Database failure metrics.
- A central `InstrumentationService` that all application code uses to emit
  metrics.
- Prometheus and Grafana services in `docker-compose.yml`.
- A Grafana dashboard with an error-code filter and failure-detail panel.
- A traffic simulation script (`scripts/simulate-traffic.sh`).
- Tests for the new instrumentation and the `/metrics` endpoint.

Out of scope for the first iteration:

- Distributed tracing (OpenTelemetry).
- Alertmanager and production alert routing.
- Long-term Prometheus storage.
- Authenticating `/metrics` for public production exposure.
- Changing the API response contract.

## 3. Current constraints

- The API uses Spark Java 2.9.4, not Spring Boot. There is no Actuator
  auto-configuration; Micrometer must be wired manually.
- Dependency construction happens in
  `backend/src/main/java/com/urlshortener/server/ServerFactory.java`.
- Routes, filters, and exception handling live in
  `backend/src/main/java/com/urlshortener/Server.java`.
- Expected failures are represented by `ApiException` with stable `status`,
  `code`, `entity`, and `reason` fields (`ErrorUtils`).
- `AuthFilter` uses Spark's `halt(401, ...)`, which bypasses the normal
  `exception(ApiException.class, ...)` mapper. The 401 must be instrumented
  inside `AuthFilter`.
- Redis is cache-aside and intentionally swallows Redis exceptions so redirects
  keep working from PostgreSQL. Cache failures therefore need to be recorded at
  the Redis layer, not only at the service layer.
- `UrlPersistence` is the single database gateway, so database failure
  instrumentation belongs there.
- `./gradlew check` enforces 95% instruction, branch, and line coverage. New
  production code needs tests.
- Grafana's default container port is `3000`, which is already used by the
  `web` service. The host mapping must use another port, e.g. `3001`.

## 4. Target architecture

```text
Spark API (port 8080)
  ├── InstrumentationService  ──> PrometheusMeterRegistry
  ├── HttpMetricsFilter       ──> http.server.* metrics
  ├── AuthFilter / Server     ──> failure reason + error_code metrics
  ├── RedisCacheStore         ──> cache hit/miss/failure metrics
  ├── UrlPersistence          ──> database failure metrics
  └── GET /metrics            ──> Prometheus text exposition

Prometheus (port 9090)
  └── scrapes api:8080/metrics every 15s

Grafana (host port 3001, container port 3000)
  └── Prometheus datasource -> dashboards
```

## 5. Key design decisions

### 5.1 Yes, HTTP metrics can be wired in `Server`

Spark exposes global `before`, `after`, and `afterAfter` filters. `Server`
already owns the HTTP lifecycle, so it is the right place to register the
instrumentation. To keep `Server` readable, put the timing/filter logic in a
small `HttpMetricsFilter`, then register it from `Server`.

Failure detail is emitted from the exact point where the failure is known:

| Failure path | Instrumentation point | Why |
| --- | --- | --- |
| `ApiException` from controllers/services | `Server` `exception(ApiException.class, ...)` | Has `code`, `entity`, `reason`, `status`. |
| Unhandled exception | `Server` `exception(Exception.class, ...)` | Maps to `500 / 900500 / internal`. |
| 401 from Basic auth | `AuthFilter` | `halt()` bypasses the custom exception mapper. |
| Route-not-found 404 | `Server.notFound` | Writes the response directly instead of throwing. |
| Unknown short code 404 | `ApiException` mapper | `UrlController` throws `shortUrlNotFound()`. |

The total request counter and latency timer are recorded once per completed
request in the HTTP filter. The failure-detail counter is recorded exactly once
at the points above. Do not emit the same failure twice.

### 5.2 One central `InstrumentationService`

All code emits through `InstrumentationService`. It owns the `MeterRegistry` and
provides:

- Low-level primitives (`increment`, `record`) so any future code can emit a
  metric without knowing Micrometer APIs.
- Typed helpers for HTTP, cache, database, and cleanup metrics.

Proposed API:

```java
public final class InstrumentationService {

    private final MeterRegistry registry;

    public InstrumentationService(MeterRegistry registry) { ... }

    // Common emit primitives. All helpers below delegate to these.
    public void increment(String metricName, Map<String, String> tags) { ... }
    public void increment(String metricName, double amount, Map<String, String> tags) { ... }
    public void record(String metricName, Duration duration, Map<String, String> tags) { ... }

    // HTTP
    public void httpRequestCompleted(String method, String route, int status, Duration latency) { ... }
    public void httpRequestFailed(String method, String route, int status,
                                  String errorCode, String entity, String reason) { ... }

    // Cache
    public void cacheLookup(String operation, boolean hit, Duration latency) { ... }
    public void cacheFailure(String operation, Throwable cause) { ... }

    // Database
    public void dbFailure(String operation, Throwable cause) { ... }

    // Background job
    public void cleanupRun(int deleted, boolean failed) { ... }

    // For tests and backward-compatible constructors.
    public static InstrumentationService noop() { ... }
}
```

Implementation notes:

- `increment` uses `Counter.builder(...).tags(...).register(registry)`.
- `record` uses `Timer.builder(...).tags(...).publishPercentileHistogram()`.
- Micrometer caches meters by name and tag set, so repeated `register` calls are
  safe and cheap.
- `noop()` can return an instance backed by an isolated `SimpleMeterRegistry`;
  it records only in memory and is not exposed.
- Tag values must be bounded. Never tag raw paths, short codes, URLs, exception
  messages, or arbitrary request data.

### 5.3 Cardinality-safe route tags

Spark does not expose the matched route template to filters. Add a
`HttpRoutes.normalize(path)` helper:

| Raw path | Normalized route tag |
| --- | --- |
| `/health` | `/health` |
| `/metrics` | `/metrics` |
| `/v1/generate` | `/v1/generate` |
| `/v1/short-url/aB12Z9` | `/v1/short-url/:id` |
| `/aB12Z9` | `/:id` |
| `/v1/does-not-exist` | `unmatched` |
| anything else | `unmatched` |

Use `ShortCodeValidator.isValid` for the short-code cases. This keeps the
number of `route` label values small. A separate `path` tag with the raw path is
explicitly not added.

### 5.4 Latency uses Prometheus histograms

Micrometer's Prometheus registry does not publish client-side percentiles.
Configure the HTTP timer with `publishPercentileHistogram()` so Prometheus gets
`_bucket` series and Grafana can compute p90/p95/p99 with
`histogram_quantile()`.

Optionally add explicit SLO buckets if the default bucket resolution is too
coarse for this service:

```java
.serviceLevelObjectives(
    Duration.ofMillis(10), Duration.ofMillis(25), Duration.ofMillis(50),
    Duration.ofMillis(100), Duration.ofMillis(250), Duration.ofMillis(500),
    Duration.ofSeconds(1), Duration.ofSeconds(2), Duration.ofSeconds(5)
)
```

## 6. Metric catalog

Micrometer names use dots; the Prometheus registry converts dots to underscores
and appends `_total` to counters.

### 6.1 HTTP metrics

| Micrometer name | Prometheus name | Type | Tags | When |
| --- | --- | --- | --- | --- |
| `http.server.requests` | `http_server_requests_total` | Counter | `method`, `route`, `status`, `outcome` | Once per completed request. `outcome` is `success` for status `< 400`, otherwise `failure`. |
| `http.server.request.duration` | `http_server_request_duration_seconds` | Timer / histogram | `method`, `route`, `outcome` | Once per completed request. |
| `http.server.failures` | `http_server_failures_total` | Counter | `method`, `route`, `status`, `error_code`, `entity`, `reason` | Once per failed request, from the failure-emission points in §5.1. |

Derived values:

```promql
# Overall total
sum(increase(http_server_requests_total[$__range]))

# Overall success
sum(increase(http_server_requests_total{outcome="success"}[$__range]))

# Overall failure
sum(increase(http_server_requests_total{outcome="failure"}[$__range]))

# Per path
sum by (route, method) (increase(http_server_requests_total[$__range]))
```

Failure reason examples already available from `ErrorUtils`:

| `error_code` | `entity` | `reason` | Source |
| --- | --- | --- | --- |
| `900400` | `url` | `Invalid url format` | `ErrorUtils.invalidUrlFormat()` |
| `901400` | `url` | `Missing mandatory field` | `ErrorUtils.missingMandatoryField()` |
| `900401` | `auth` | `Unauthorized` | `ErrorUtils.unauthorized()` |
| `900404` | `url` | `Short url not found or expired` | `ErrorUtils.shortUrlNotFound()` |
| `900404` | `route` | `Route not found` | `ErrorUtils.routeNotFound()` |
| `900500` | `internal` | `Internal server error` | `ErrorUtils.internalServerError()` |

### 6.2 Cache metrics

| Micrometer name | Prometheus name | Type | Tags | When |
| --- | --- | --- | --- | --- |
| `urlshortener.cache.requests` | `urlshortener_cache_requests_total` | Counter | `operation` (`get`), `result` (`hit`, `miss`) | Every cache lookup at the `CacheStore` boundary. |
| `urlshortener.cache.request.duration` | `urlshortener_cache_request_duration_seconds` | Timer | `operation`, `result` | Cache lookup latency. Optional but useful. |
| `urlshortener.cache.failures` | `urlshortener_cache_failures_total` | Counter | `operation` (`get`, `put`, `delete`, `ping`), `exception` | Every swallowed Redis exception inside `RedisCacheStore`. |

Recommended implementation:

- Add `InstrumentedCacheStore implements CacheStore` as a decorator around the
  real cache. It records hit/miss and lookup latency.
- Keep failure counters inside `RedisCacheStore` because that class is the only
  place that sees the swallowed Redis exception. A decorator cannot distinguish
  a Redis failure from an ordinary miss after `RedisCacheStore.get()` returns
  `Optional.empty()`.
- Wire it in `ServerFactory`:

```java
CacheStore redis = new RedisCacheStore(config, instrumentation);
CacheStore cache = new InstrumentedCacheStore(redis, instrumentation);
```

### 6.3 Database metrics

| Micrometer name | Prometheus name | Type | Tags | When |
| --- | --- | --- | --- | --- |
| `urlshortener.db.failures` | `urlshortener_db_failures_total` | Counter | `operation` (`insert`, `find_active`, `delete_expired`, `ping`), `exception` | Every `UrlPersistence` catch block. |

No database success counter is added, per the requirement. Hikari's Micrometer
integration supplies connection-pool health separately.

The `exception` tag should be a bounded class name such as
`SQLException` or `RepositoryException`; do not tag the message or stack trace.

### 6.4 Cleanup job metrics (small addition, useful for operations)

| Micrometer name | Prometheus name | Type | Tags | When |
| --- | --- | --- | --- | --- |
| `urlshortener.cleanup.runs` | `urlshortener_cleanup_runs_total` | Counter | `result` (`success`, `failure`) | Each cleanup pass. |
| `urlshortener.cleanup.deleted` | `urlshortener_cleanup_deleted_total` | Counter | none | Amount = rows deleted in the pass. |

### 6.5 Runtime and pool metrics (automatic)

Bind these at startup:

- `JvmMemoryMetrics`: `jvm_memory_used_bytes`, `jvm_memory_max_bytes`
- `JvmGcMetrics`: `jvm_gc_pause_seconds_*`, `jvm_gc_memory_*`
- `ProcessorMetrics`: `system_cpu_usage`, `process_cpu_usage`
- `UptimeMetrics`: `process_uptime_seconds`
- `ClassLoaderMetrics`: `jvm_classes_loaded_classes`
- Hikari via `MicrometerMetricsTrackerFactory`:
  - `hikaricp_connections_active`
  - `hikaricp_connections_idle`
  - `hikaricp_connections_pending`
  - `hikaricp_connections_acquire_seconds`
  - `hikaricp_connections_timeout_total`

Verify the exact Hikari tag names (`pool`, `state`, etc.) against the actual
`/metrics` output after implementation; they vary slightly by Hikari version.

## 7. Backend implementation

### 7.1 Dependency

Add to `backend/build.gradle`:

```xml
<dependency>
    <groupId>io.micrometer</groupId>
    <artifactId>micrometer-registry-prometheus</artifactId>
    <version>1.14.x</version>
</dependency>
```

`micrometer-registry-prometheus` pulls in `micrometer-core` and the Prometheus
text-format client. The existing Gradle build will include it in
`url-shortener-api.jar`.

### 7.2 Registry creation and lifecycle

Add `MetricsRegistryFactory` (or a static method in `ServerFactory`) that builds
the registry once:

```java
PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
registry.config().commonTags("application", "url-shortener-api");

new JvmMemoryMetrics().bindTo(registry);
new JvmGcMetrics().bindTo(registry);
new ProcessorMetrics().bindTo(registry);
new UptimeMetrics().bindTo(registry);
new ClassLoaderMetrics().bindTo(registry);

InstrumentationService instrumentation = new InstrumentationService(registry);
```

`JvmGcMetrics` may hold resources (JFR listeners in recent Micrometer versions).
Keep the instance and close it, or close the registry, during shutdown.

`ServerFactory` wiring changes:

```java
PrometheusMeterRegistry registry = MetricsRegistryFactory.create();
HikariDataSource dataSource = createDataSource(config, registry);
...
CacheStore redis = new RedisCacheStore(config, instrumentation);
CacheStore cache = new InstrumentedCacheStore(redis, instrumentation);
UrlPersistence persistence = new UrlPersistence(jdbi, instrumentation);
ExpiredUrlCleanupJob cleanupJob = new ExpiredUrlCleanupJob(persistence, config, instrumentation);
...
return new Server(config, ..., instrumentation, registry);
```

Close the registry in `Server.close()` after the HTTP server, cleanup job, cache,
and datasource are closed.

### 7.3 HTTP wiring in `Server`

`Server` gains:

- `InstrumentationService instrumentation`
- `PrometheusMeterRegistry registry` (for `/metrics` only)

In `configureHttp()` or `configureRoutes()`, register the filter:

```java
HttpMetricsFilter httpMetrics = new HttpMetricsFilter(instrumentation);
before(httpMetrics::before);
after(httpMetrics::after);      // verify final status; switch to afterAfter if needed
```

`before` stores `System.nanoTime()` in a request attribute.
`after` computes the duration and calls
`instrumentation.httpRequestCompleted(method, route, status, duration)`.

Important verification: the integration test must confirm that 401, 400, 404,
and 500 responses are recorded with the correct final status. Spark's `after`
filters normally run in a `finally` block after the exception mapper has set the
status. If that is not the case in Spark 2.9.4, use `afterAfter` for the
completion hook.

### 7.4 Failure instrumentation points

Modify `Server.configureErrorHandling()`:

```java
exception(ApiException.class, (exception, request, response) -> {
    instrumentation.httpRequestFailed(
            request.requestMethod(),
            HttpRoutes.normalize(request.pathInfo()),
            exception.status(),
            exception.code(),
            exception.entity(),
            exception.reason()
    );
    ErrorWriter.write(response, (ApiException) exception);
});

exception(Exception.class, (exception, request, response) -> {
    instrumentation.httpRequestFailed(
            request.requestMethod(),
            HttpRoutes.normalize(request.pathInfo()),
            500,
            "900500",
            "internal",
            "Internal server error"
    );
    LOGGER.error("Unhandled error for {} {}", request.requestMethod(), request.pathInfo(), exception);
    ErrorWriter.write(response, ErrorUtils.internalServerError());
});
```

Modify `Server.notFound`:

```java
private Object notFound(Request request, Response response) {
    instrumentation.httpRequestFailed(
            request.requestMethod(),
            HttpRoutes.normalize(request.pathInfo()),
            404,
            "900404",
            "route",
            "Route not found"
    );
    return ErrorWriter.write(response, ErrorUtils.routeNotFound());
}
```

Modify `AuthFilter`:

- Add `InstrumentationService` to the constructor (keep an overload that uses
  `InstrumentationService.noop()` for existing tests).
- In `unauthorized(...)`, call
  `instrumentation.httpRequestFailed(... 401, "900401", "auth", "Unauthorized")`
  before `halt(...)`.

Do not add failure instrumentation to `UrlController`; it already throws
`ApiException`, which the mapper handles.

### 7.5 `/metrics` endpoint

In `Server.configureRoutes()`, add before the catch-all `/:id` route:

```java
get("/metrics", (request, response) -> {
    response.type(registry.getContentType());
    return registry.scrape();
});
```

Register it before `get("/:id", urlController::redirect)`, mirroring the existing
`/health` ordering. The existing `AuthFilter` only guards `/v1/generate`, so
`/metrics` is public by default, which is what Prometheus needs.

Local-only security note: port `8080` is published by Compose, so `/metrics` is
also reachable from the host. That is acceptable for local development. For
production, keep it on an internal network or add a scrape token via
Prometheus `authorization` configuration.

### 7.6 Cache instrumentation

Add `InstrumentedCacheStore`:

```java
public final class InstrumentedCacheStore implements CacheStore {
    private final CacheStore delegate;
    private final InstrumentationService instrumentation;

    @Override
    public Optional<String> get(String key) {
        long start = System.nanoTime();
        Optional<String> value = delegate.get(key);
        instrumentation.cacheLookup("get", value.isPresent(),
                Duration.ofNanos(System.nanoTime() - start));
        return value;
    }

    // put/delete/ping delegate; failures are recorded by RedisCacheStore.
}
```

Modify `RedisCacheStore`:

- Add `InstrumentationService` to the constructor; keep the existing
  `RedisCacheStore(AppConfig)` overload delegating to
  `InstrumentationService.noop()`.
- In each `catch (RuntimeException exception)` block, call
  `instrumentation.cacheFailure("get" | "put" | "delete" | "ping", exception)`.
- Keep the existing warn logs and graceful fallback behavior.

### 7.7 Database instrumentation

Modify `UrlPersistence`:

- Add `InstrumentationService` field.
- Keep `UrlPersistence(Jdbi)` as an overload using
  `InstrumentationService.noop()`.
- Add `UrlPersistence(Jdbi, InstrumentationService)`.
- In every catch block, call
  `instrumentation.dbFailure("insert" | "find_active" | "delete_expired" | "ping", exception)`
  before translating/rethrowing or returning `false`.

### 7.8 Cleanup job instrumentation

Modify `ExpiredUrlCleanupJob`:

- Add `InstrumentationService` to the constructor; keep an overload for tests.
- On a successful pass: `instrumentation.cleanupRun(totalDeleted, false)`.
- On failure: `instrumentation.cleanupRun(0, true)` in the existing catch block.

### 7.9 Registry shutdown

`Server.close()` should close, in order:

1. Spark HTTP server
2. Cleanup job
3. Cache store
4. Data source
5. Prometheus registry / JVM binders

## 8. Local observability stack

### 8.1 `docker-compose.yml` additions

Add services:

```yaml
prometheus:
  image: prom/prometheus:v2.55.1
  container_name: url-shortener-prometheus
  command:
    - --config.file=/etc/prometheus/prometheus.yml
    - --storage.tsdb.path=/prometheus
    - --storage.tsdb.retention.time=15d
    - --web.enable-lifecycle
  ports:
    - "9090:9090"
  volumes:
    - ./monitoring/prometheus.yml:/etc/prometheus/prometheus.yml:ro
    - prometheus-data:/prometheus
  depends_on:
    api:
      condition: service_healthy
  restart: unless-stopped

grafana:
  image: grafana/grafana:11.3.0
  container_name: url-shortener-grafana
  environment:
    GF_SECURITY_ADMIN_USER: "${GRAFANA_ADMIN_USER:-admin}"
    GF_SECURITY_ADMIN_PASSWORD: "${GRAFANA_ADMIN_PASSWORD:-admin}"
    GF_USERS_ALLOW_SIGN_UP: "false"
  ports:
    - "3001:3000"
  volumes:
    - ./monitoring/grafana/provisioning:/etc/grafana/provisioning:ro
    - ./monitoring/grafana/dashboards:/var/lib/grafana/dashboards:ro
    - grafana-data:/var/lib/grafana
  depends_on:
    - prometheus
  restart: unless-stopped
```

Add named volumes:

```yaml
volumes:
  pgdata:
  prometheus-data:
  grafana-data:
```

Add to `.env.example`:

```dotenv
GRAFANA_ADMIN_USER=admin
GRAFANA_ADMIN_PASSWORD=admin
```

Do not map Grafana to host port `3000`; that belongs to `web`.

### 8.2 Prometheus configuration

Create `monitoring/prometheus.yml`:

```yaml
global:
  scrape_interval: 15s
  evaluation_interval: 15s

scrape_configs:
  - job_name: url-shortener-api
    metrics_path: /metrics
    static_configs:
      - targets: ["api:8080"]
```

`api:8080` works because Prometheus and the API share the Compose network. If
Prometheus runs outside Compose, change the target to
`host.docker.internal:8080` (and add `extra_hosts: ["host.docker.internal:host-gateway"]`
on Linux), or use the host's reachable address.

Optional: add a `prometheus` self-scrape and a `postgres`/`redis` exporter later;
not required for this iteration.

### 8.3 Grafana provisioning

Directory layout:

```text
monitoring/
  prometheus.yml
  grafana/
    provisioning/
      datasources/prometheus.yml
      dashboards/url-shortener.yml
    dashboards/url-shortener.json
```

`monitoring/grafana/provisioning/datasources/prometheus.yml`:

```yaml
apiVersion: 1

datasources:
  - name: Prometheus
    type: prometheus
    access: proxy
    url: http://prometheus:9090
    isDefault: true
    editable: false
```

`monitoring/grafana/provisioning/dashboards/url-shortener.yml`:

```yaml
apiVersion: 1

providers:
  - name: URL Shortener
    orgId: 1
    folder: URL Shortener
    type: file
    disableDeletion: false
    updateIntervalSeconds: 30
    options:
      path: /var/lib/grafana/dashboards
```

Create the dashboard in the Grafana UI against the live Prometheus datasource,
then export it as JSON to
`monitoring/grafana/dashboards/url-shortener.json`. Provisioning then loads it
on every stack start.

## 9. Grafana dashboard

### 9.1 Variables

| Variable | Query | Purpose |
| --- | --- | --- |
| `$route` | `label_values(http_server_requests_total, route)` | Filter traffic and latency by path. Multi-select + All. |
| `$method` | `label_values(http_server_requests_total, method)` | Optional method filter. Multi-select + All. |
| `$error_code` | `label_values(http_server_failures_total, error_code)` | Required failure filter. Multi-select + All. |

### 9.2 Panels

**Row 1: Overview**

| Panel | Type | PromQL |
| --- | --- | --- |
| Total requests | Stat | `sum(increase(http_server_requests_total{route=~"$route",method=~"$method"}[$__range]))` |
| Successful requests | Stat | `sum(increase(http_server_requests_total{outcome="success",route=~"$route",method=~"$method"}[$__range]))` |
| Failed requests | Stat | `sum(increase(http_server_requests_total{outcome="failure",route=~"$route",method=~"$method"}[$__range]))` |
| Failure rate | Stat | `sum(rate(http_server_requests_total{outcome="failure",route=~"$route",method=~"$method"}[$__rate_interval])) / clamp_min(sum(rate(http_server_requests_total{route=~"$route",method=~"$method"}[$__rate_interval])), 1)` |
| p99 latency | Stat | `histogram_quantile(0.99, sum by (le) (rate(http_server_request_duration_seconds_bucket{route=~"$route",method=~"$method"}[$__rate_interval])))` |

**Row 2: Traffic**

| Panel | Type | PromQL |
| --- | --- | --- |
| Requests by route | Time series | `sum by (route) (rate(http_server_requests_total{route=~"$route",method=~"$method"}[$__rate_interval]))` |
| Requests by status | Time series | `sum by (status) (rate(http_server_requests_total{route=~"$route",method=~"$method"}[$__rate_interval]))` |
| Per-path totals | Table | `sum by (route, method) (increase(http_server_requests_total{route=~"$route",method=~"$method"}[$__range]))` |

**Row 3: Latency**

| Panel | Type | PromQL |
| --- | --- | --- |
| p90 latency by route | Time series | `histogram_quantile(0.90, sum by (le, route) (rate(http_server_request_duration_seconds_bucket{route=~"$route",method=~"$method"}[$__rate_interval])))` |
| p95 latency by route | Time series | `histogram_quantile(0.95, sum by (le, route) (rate(http_server_request_duration_seconds_bucket{route=~"$route",method=~"$method"}[$__rate_interval])))` |
| p99 latency by route | Time series | `histogram_quantile(0.99, sum by (le, route) (rate(http_server_request_duration_seconds_bucket{route=~"$route",method=~"$method"}[$__rate_interval])))` |
| Per-path p95 | Table | `histogram_quantile(0.95, sum by (le, route) (rate(http_server_request_duration_seconds_bucket{route=~"$route"}[$__range])))` |

Set the panel unit to `seconds`.

**Row 4: Failures**

| Panel | Type | PromQL |
| --- | --- | --- |
| Failures over time by error code | Time series | `sum by (error_code) (rate(http_server_failures_total{error_code=~"$error_code"}[$__rate_interval]))` |
| Failure detail | Table | `sum by (error_code, entity, reason, route, method) (increase(http_server_failures_total{error_code=~"$error_code"}[$__range]))` |
| Failure ratio by route | Time series | `sum by (route) (rate(http_server_requests_total{outcome="failure",route=~"$route"}[$__rate_interval])) / clamp_min(sum by (route) (rate(http_server_requests_total{route=~"$route"}[$__rate_interval])), 1)` |

The failure-detail table should show the columns `error_code`, `entity`,
`reason`, `route`, `method`, and the increase value. The `$error_code` variable
is what lets the user filter to `900401`, `900404`, etc.

**Row 5: Cache**

| Panel | Type | PromQL |
| --- | --- | --- |
| Cache hit ratio | Stat / gauge | `sum(rate(urlshortener_cache_requests_total{result="hit"}[$__rate_interval])) / clamp_min(sum(rate(urlshortener_cache_requests_total{result=~"hit|miss"}[$__rate_interval])), 1)` |
| Hits vs misses | Time series | `sum by (result) (rate(urlshortener_cache_requests_total[$__rate_interval]))` |
| Cache failures | Time series | `sum by (operation) (rate(urlshortener_cache_failures_total[$__rate_interval]))` |

**Row 6: Database and runtime**

| Panel | Type | PromQL |
| --- | --- | --- |
| DB failures by operation | Time series | `sum by (operation, exception) (rate(urlshortener_db_failures_total[$__rate_interval]))` |
| DB failures total | Stat | `sum(increase(urlshortener_db_failures_total[$__range]))` |
| Hikari active connections | Time series | `hikaricp_connections_active{pool="url-shortener-db"}` |
| Hikari pending connections | Time series | `hikaricp_connections_pending{pool="url-shortener-db"}` |
| JVM heap used | Time series | `jvm_memory_used_bytes{area="heap"}` |
| Process CPU | Time series | `process_cpu_usage` |

If a metric family is absent until its first event (for example
`urlshortener_db_failures_total` before any DB error), configure the panel's
"No value" setting to `0` so the dashboard does not look broken.

## 10. Traffic simulation script

Create `scripts/simulate-traffic.sh`, executable, following the style of
`scripts/smoke-test.sh` (`set -euo pipefail`, `curl`, no `jq` dependency).

### 10.1 Usage

```bash
scripts/simulate-traffic.sh [options]

Options:
  --base-url URL       API base URL (default: http://localhost:8080)
  --iterations N       Redirect hits per generated link (default: 100)
  --concurrency N      Parallel redirect requests (default: 5)
  --generate N         Number of valid links to create (default: 5)
  --failures N         Number of each failure scenario to send (default: 10)
  --force-cache-miss   Delete the Redis key for the first link before hitting it
  --check-metrics      Assert that expected metric families exist on /metrics
  --help               Show help

Environment:
  BASIC_AUTH_USERNAME  default: admin
  BASIC_AUTH_PASSWORD  default: admin
  SMOKE_DESTINATION    default: https://example.com/simulate-traffic
  REDIS_HOST           default: localhost (for --force-cache-miss)
  REDIS_PORT           default: 6379
```

### 10.2 Traffic scenarios

The script should produce all of these within one run:

| Scenario | Request | Expected status | Metrics exercised |
| --- | --- | --- | --- |
| Health | `GET /health` | `200` | `http.server` success, `/health` route |
| Missing auth | `POST /v1/generate` without auth | `401` | failure `900401`, `auth`, `Unauthorized` |
| Invalid URL | `POST /v1/generate` with `{"url":"not-a-url"}` | `400` | failure `900400`, `url`, `Invalid url format` |
| Missing body/field | `POST /v1/generate` with `{}` | `400` | failure `901400`, `url`, `Missing mandatory field` |
| Valid generate | `POST /v1/generate` with a real URL + Basic auth | `200` | generate success, link generation |
| Valid redirect | `GET /{shortCode}` repeated N times | `302` | `/:id` success, cache hits, latency |
| Unknown short code | `GET /{random valid-format code}` repeated | `404` | failure `900404`, `url`, cache misses |
| Unknown route | `GET /v1/does-not-exist` repeated | `404` | failure `900404`, `route` |
| Cache miss on a real link | `--force-cache-miss`, then `GET /{shortCode}` | `302` | cache miss + DB fallback + cache hit afterward |

The force-miss step uses `redis-cli DEL url:{shortCode}` if `redis-cli` is
available, otherwise prints a warning and skips it. The rest of the script still
produces hits and misses via valid/unknown short codes.

### 10.3 Script behavior

1. Validate that the API health endpoint responds.
2. Create `--generate` valid links. Capture the first full short URL using the
   same `sed` extraction used by `scripts/smoke-test.sh`.
3. Optionally delete the Redis key for the first link to force a real cache
   miss.
4. Send failure scenarios `--failures` times.
5. Hit valid short URLs `--iterations` times, using `--concurrency` parallel
   `curl` processes.
6. Send unknown short-code and unknown-route requests to populate 404 metrics.
7. Count status codes and fail if any response differs from the expected status.
8. With `--check-metrics`, fetch `/metrics` and assert the presence of:
   - `http_server_requests_total`
   - `http_server_request_duration_seconds_bucket`
   - `http_server_failures_total`
   - `urlshortener_cache_requests_total`
   - `hikaricp_connections_active`
9. Print a short summary:
   - number of requests sent
   - status-code counts
   - Prometheus URL
   - Grafana URL (`http://localhost:3001`)

The script should be safe to run repeatedly. It creates a small number of rows
per run; do not generate a new link for every redirect hit.

### 10.4 Optional companion: CI smoke test

Extend `scripts/smoke-test.sh` with a lightweight `/metrics` assertion:

```bash
curl -fsS "$BASE_URL/metrics" | grep -q 'http_server_requests_total'
```

Keep the heavier `simulate-traffic.sh` out of CI by default so the pipeline stays
fast and deterministic. It is a local/demo tool.

## 11. Tests and coverage

The 95% JaCoCo gate applies to the new production code. Add tests as follows.

### 11.1 Unit tests

- `InstrumentationServiceTest`
  - Counter increments for total/success/failure.
  - Timer records a non-zero count and publishes histogram buckets.
  - Failure counter carries `error_code`, `entity`, and `reason` tags.
  - `noop()` does not throw.
- `HttpRoutesTest`
  - `/health`, `/metrics`, `/v1/generate`
  - `/v1/short-url/abc123` -> `/v1/short-url/:id`
  - `/abc123` -> `/:id`
  - `/v1/does-not-exist` -> `unmatched`
  - `/` and arbitrary paths -> `unmatched`
- `InstrumentedCacheStoreTest`
  - Present value -> `result=hit`.
  - Empty value -> `result=miss`.
  - Latency timer is recorded.
- `UrlPersistenceTest` additions
  - A failing Jdbi handle increments `urlshortener.db.failures` with the right
    operation tag.
  - Existing behavior and exceptions are unchanged.
- `ExpiredUrlCleanupJobTest` additions
  - Successful cleanup increments `cleanup.runs{result="success"}` and
    `cleanup.deleted` by the deleted count.
  - Failure increments `cleanup.runs{result="failure"}`.

### 11.2 `ApiIntegrationTest` additions

Use a `SimpleMeterRegistry` (or the real Prometheus registry) when constructing
the `Server`, and scrape the registry directly or request `/metrics`:

- `GET /metrics` returns `200`, the Prometheus content type, and contains
  `http_server_requests_total`.
- After a successful `GET /health`, the counter contains
  `route="/health"`, `outcome="success"`.
- After `POST /v1/generate` without auth, the failure counter contains
  `error_code="900401"`, `entity="auth"`, `reason="Unauthorized"`, and
  `route="/v1/generate"`.
- After an invalid URL, the failure counter contains `900400` and the reason.
- After an unknown short code, the failure counter contains `900404`,
  `entity="url"`.
- After an unknown route, the failure counter contains `900404`,
  `entity="route"`.
- A 302 redirect is counted as `outcome="success"` on `route="/:id"`.
- The latency metric includes `_bucket` series (proves percentile histograms are
  enabled).
- Cache metrics: use an instrumented cache wrapper in the test, or assert them
  in `JavaServiceIntegrationTest` where Redis is real.

### 11.3 `JavaServiceIntegrationTest` additions

The Testcontainers suite has real Redis and PostgreSQL. After generating and
resolving a link:

- Assert `urlshortener_cache_requests_total{result="hit"}` is present.
- Hit an unknown valid-format code and assert `result="miss"`.
- Optionally stop Redis and assert `urlshortener_cache_failures_total` appears,
  while `/health` reports `DEGRADED` and redirects still work from PostgreSQL.

### 11.4 Commands

```bash
cd backend
./gradlew check

npm --prefix frontend run build

docker compose config >/dev/null
docker compose up -d --build
bash scripts/smoke-test.sh http://localhost:8080
bash scripts/simulate-traffic.sh --iterations 50 --failures 5
curl -fsS http://localhost:8080/metrics | head
```

## 12. Files to add and change

### Backend

```text
backend/build.gradle
backend/src/main/java/com/urlshortener/metrics/InstrumentationService.java
backend/src/main/java/com/urlshortener/metrics/HttpMetricsFilter.java
backend/src/main/java/com/urlshortener/metrics/HttpRoutes.java
backend/src/main/java/com/urlshortener/metrics/MetricsRegistryFactory.java
backend/src/main/java/com/urlshortener/repository/cache/InstrumentedCacheStore.java
backend/src/main/java/com/urlshortener/Server.java
backend/src/main/java/com/urlshortener/server/ServerFactory.java
backend/src/main/java/com/urlshortener/filter/AuthFilter.java
backend/src/main/java/com/urlshortener/repository/UrlPersistence.java
backend/src/main/java/com/urlshortener/repository/cache/RedisCacheStore.java
backend/src/main/java/com/urlshortener/service/ExpiredUrlCleanupJob.java
```

### Tests

```text
backend/src/test/java/com/urlshortener/metrics/InstrumentationServiceTest.java
backend/src/test/java/com/urlshortener/metrics/HttpRoutesTest.java
backend/src/test/java/com/urlshortener/repository/cache/InstrumentedCacheStoreTest.java
backend/src/test/java/com/urlshortener/server/ApiIntegrationTest.java
backend/src/test/java/com/urlshortener/repository/UrlPersistenceTest.java
backend/src/test/java/com/urlshortener/service/ExpiredUrlCleanupJobTest.java
backend/src/test/java/com/urlshortener/JavaServiceIntegrationTest.java
```

### Local stack and tooling

```text
docker-compose.yml
.env.example
monitoring/prometheus.yml
monitoring/grafana/provisioning/datasources/prometheus.yml
monitoring/grafana/provisioning/dashboards/url-shortener.yml
monitoring/grafana/dashboards/url-shortener.json
scripts/simulate-traffic.sh
scripts/smoke-test.sh                 # add /metrics assertion
```

### Documentation

```text
README.md                            # stack table, URLs, metrics section
docs/operations.md                   # start/stop, ports, troubleshooting
AGENTS.md                            # project map and commands
```

## 13. Implementation order

1. **Foundation**
   - Add the Micrometer dependency.
   - Create `InstrumentationService` and `MetricsRegistryFactory`.
   - Add `HttpRoutes`.
   - Add unit tests for both.
2. **HTTP metrics**
   - Add `HttpMetricsFilter`.
   - Wire `before`/`after` in `Server`.
   - Add `/metrics`.
   - Instrument the `ApiException`, generic exception, `notFound`, and
     `AuthFilter` paths.
   - Add integration tests for all status paths.
3. **Cache metrics**
   - Add `InstrumentedCacheStore`.
   - Instrument `RedisCacheStore` failures.
   - Wire both in `ServerFactory`.
   - Add unit/integration tests.
4. **Database and cleanup metrics**
   - Instrument `UrlPersistence` catch blocks.
   - Instrument `ExpiredUrlCleanupJob`.
   - Add tests.
5. **Local stack**
   - Add Prometheus and Grafana to Compose.
   - Add Prometheus config and Grafana provisioning.
   - Run the stack and verify `http://localhost:9090/targets`.
6. **Dashboard**
   - Build panels in Grafana.
   - Export JSON into `monitoring/grafana/dashboards/`.
   - Verify provisioning on a fresh `docker compose up`.
7. **Traffic script**
   - Implement `scripts/simulate-traffic.sh`.
   - Run it against the stack.
   - Verify all panels populate.
8. **Documentation and quality gates**
   - Update README, operations runbook, and AGENTS.md.
   - Run `./gradlew check`, frontend build, Compose smoke test.
   - Check for high-cardinality tags in `/metrics`.

## 14. Acceptance criteria

- `GET http://localhost:8080/metrics` returns Prometheus text with:
  - `http_server_requests_total`
  - `http_server_request_duration_seconds_bucket`
  - `http_server_failures_total`
  - `urlshortener_cache_requests_total`
  - `urlshortener_cache_failures_total` after a Redis failure
  - `urlshortener_db_failures_total` after a DB failure
  - Hikari and JVM families
- Prometheus target `url-shortener-api` is `UP` at
  `http://localhost:9090/targets`.
- Grafana at `http://localhost:3001` shows the provisioned dashboard.
- Overall total, success, and failure stat panels move after running
  `simulate-traffic.sh`.
- Per-route traffic and p90/p95/p99 latency panels show values for `/health`,
  `/v1/generate`, `/:id`, and `unmatched`.
- The failure-detail table shows `901400`, `900400`, `900401`, and `900404`
  rows with `reason`, `entity`, `route`, and `method`.
- Filtering the failure table by `$error_code` works.
- Cache hit ratio, hits, and misses move during the scripted traffic.
- Stopping PostgreSQL and hitting a cache-miss request produces a non-zero
  `urlshortener_db_failures_total`; restarting PostgreSQL restores normal
  operation.
- Error responses and the `{success:false,errors:[...]}` envelope are unchanged.
- `./gradlew check` passes the 95% coverage gate.
- `docker compose config` and the existing smoke test still pass.
- No metric tag contains a raw path, short code, URL, or exception message.

## 15. Risks and mitigations

| Risk | Mitigation |
| --- | --- |
| High-cardinality labels from raw paths/codes | Normalize routes with `HttpRoutes`; never tag raw paths or short codes. |
| Prometheus percentile inaccuracy | Use `publishPercentileHistogram()` and optionally explicit SLO buckets; document that p90/p95/p99 are histogram estimates. |
| Spark `after` filter ordering | Integration-test 401/400/404/500 paths; switch to `afterAfter` if the final status is not visible in `after`. |
| `halt()` bypasses exception mappers | Instrument `AuthFilter` directly for the 401. |
| `/metrics` is publicly reachable on port 8080 | Acceptable locally; document internal-only or token-protected exposure for production. |
| Grafana port conflict with the UI | Map Grafana to host `3001`, keep container port `3000`. |
| Hikari metric names differ by version | Verify actual names in `/metrics` and adjust dashboard queries. |
| Coverage gate failures | Add focused unit tests for every new class and integration tests for all HTTP failure paths. |
| Metric families absent until first event | Set Grafana "No value" to `0`; optionally pre-register base meters. |
| Redis failure looks like a cache miss | Keep failure counters inside `RedisCacheStore` and hit/miss counters in `InstrumentedCacheStore`. |
| Cache hit after `generate` hides real misses | Use the script's `--force-cache-miss` option and unknown-code requests to exercise both paths. |
