# Operations Runbook

This runbook covers the local Docker Compose stack and the production concerns
that matter for the URL shortener. Design rationale lives in
[system-design.md](./system-design.md).

## 1. Local stack

### Start

```bash
cd url-shortener
cp .env.example .env
docker compose up --build
```

### URLs

| Service | URL |
| --- | --- |
| UI | <http://localhost:3000> |
| API | <http://localhost:8080> |
| Health | <http://localhost:8080/health> |
| Prometheus metrics | <http://localhost:8080/metrics> |
| Prometheus | <http://localhost:9090> |
| Grafana | <http://localhost:3001> |
| API dashboard | <http://localhost:3001/d/url-shortener-api/url-shortener-api-observability> |
| Logs & traces dashboard | <http://localhost:3001/d/url-shortener-logs/url-shortener-logs-and-traces> |
| Log Explorer dashboard | <http://localhost:3001/d/url-shortener-log-explorer/url-shortener-log-explorer> |
| Analytics dashboard | <http://localhost:3001/d/url-shortener-analytics/url-shortener-analytics-pipeline> |
| Logs Drilldown | <http://localhost:3001/a/grafana-lokiexplore-app/explore?var-ds=loki> |
| PostgreSQL | `localhost:5432` (`urlshortener` / `urlshortener`) |
| Redis | `localhost:6379` |

Default Basic credentials: `admin` / `admin`. Grafana uses
`GRAFANA_ADMIN_USER` / `GRAFANA_ADMIN_PASSWORD` (default `admin` / `admin`).

Compose also reads `URL_TTL_DAYS`, `CLEANUP_INTERVAL_MINUTES`,
`CLEANUP_BATCH_SIZE`, `REDIS_MAXMEMORY`, `GRAFANA_ADMIN_USER`, and
`GRAFANA_ADMIN_PASSWORD` from `.env`. The local defaults are 30 days, hourly
cleanup, a 256 MB Redis cap, and `admin` / `admin` for Grafana. The Codespaces
demo overrides the TTL and cleanup interval with 3 days and 15-minute cleanup;
see §13.

### Stop

```bash
docker compose down
```

Remove the database volume as well:

```bash
docker compose down -v
```

### Logs

```bash
docker compose logs -f api
docker compose logs -f web
docker compose logs -f postgres redis
```

### Rebuild one service

```bash
docker compose build api
docker compose up -d api
```

## 2. Health and readiness

```bash
curl -s http://localhost:8080/health | jq
```

| Status | HTTP | Meaning | Action |
| --- | ---: | --- | --- |
| `UP` | 200 | DB and Redis reachable. | None. |
| `DEGRADED` | 200 | DB up, Redis down. Redirects fall back to PostgreSQL. | Check Redis; expect higher latency and DB load. |
| `DOWN` | 503 | DB down. Generate and cache misses fail. | Restore PostgreSQL. |

The Compose healthcheck considers only HTTP status. A `DEGRADED` API is still
healthy from the container's perspective because it can serve redirects.

## 3. Observability stack

Compose also runs Prometheus and Grafana:

## 3a. Logs & traces (Loki + Tempo)

The local stack now includes log and trace backends:

- **Promtail** tails Docker container logs and pushes them to **Loki**.
- **API logs** are structured JSON (Logback + logstash encoder) and include `requestId`, `method`, normalized `route`, `status`, `latency_ms`, and (when present) `trace_id`/`span_id`.
- **Tempo** receives traces via OTLP (`4317` gRPC / `4318` HTTP). The API runs with the OpenTelemetry Java agent (configured in the container) so HTTP/JDBC/Jedis spans are emitted with minimal code changes.
- **Grafana** is the single UI: Prometheus (metrics) + Loki (logs) + Tempo (traces).

### Log exploration

The primary log UX is the bundled **Grafana Logs Drilldown** app
(<http://localhost:3001/a/grafana-lokiexplore-app/explore?var-ds=loki>): search,
add-filter, a searchable field list, hit counts and dynamic log columns. It is an
app plugin, so it is not provisioned as dashboard JSON; its URL state (filters,
fields and time range) is shareable.

The provisioned **Log Explorer** dashboard
(<http://localhost:3001/d/url-shortener-log-explorer/url-shortener-log-explorer>)
is a lightweight landing page: matching-log count, volume by level and service,
and a preview stream. Its links and every Loki panel's
**⋮ → Open in Grafana Logs Drilldown** action open Drilldown with the current time
range. Dashboard filters (`service`, `level`, `container`, `search`) scope only the
summary panels.

Dashboard URLs remain shareable "saved searches" for the summary:

```text
# API errors, last 6 hours
http://localhost:3001/d/url-shortener-log-explorer/url-shortener-log-explorer?var-service=api&var-level=ERROR&from=now-6h&to=now

# case-insensitive regex search
http://localhost:3001/d/url-shortener-log-explorer/url-shortener-log-explorer?var-search=timeout%7Crefused&from=now-24h&to=now
```

Drilldown URLs are shareable too, for example
`http://localhost:3001/a/grafana-lokiexplore-app/explore/service/api/logs?var-ds=loki&from=now-6h&to=now`.
The dashboard search box is a case-insensitive regex (`.*` matches everything).
Defaults are `now-1h` and 30s refresh; the preview stream caps at 500 lines. Loki
retains 7 days of logs and runs the pattern ingester for Drilldown.

Loki calls the API service `api` (Compose service label), while Tempo uses
`service.name=url-shortener-api`. Use `api` in Loki queries and Drilldown links;
the Tempo trace panel uses the full name.

### Useful Grafana/LogQL queries

Open Grafana Explore -> Loki (`loki` datasource):

```logql
{service="api"}
{service="api"} | json | level=~"ERROR|WARN"
{service="api"} | json | route="/v1/generate"
{service="api"} | json | requestId="YOUR_REQUEST_ID"
{service="api"} | json | status >= 400
```

### Correlation workflow (easy debugging)

1. Find a spike in the metrics dashboard (e.g. 5xx or high latency).
2. Switch to **Explore -> Loki** and query `{service="api"} | json | status >= 500` for the same time range.
3. Open a log line details: use `requestId` for support/debugging, and `trace_id` to jump to Tempo.
4. In Tempo, inspect the trace waterfall (HTTP span + JDBC/Jedis spans) to see where time/errors happened.
5. From Tempo, use "Logs for this trace" to pivot back to Loki.

Every API response includes `X-Request-Id`. If a user reports an error, ask for that header value and search Loki by `requestId`.

### Quick local checks

```bash
# Loki ready
curl -sS http://localhost:3100/ready

# Tempo ready
curl -sS http://localhost:3200/ready

# Recent API logs via Loki API
curl -G -sS 'http://localhost:3100/loki/api/v1/query_range' \
  --data-urlencode 'query={service="api"}' --data-urlencode 'limit=20' | jq '.data.result[0].values[-5:]'
```


| Service | Host URL | Purpose |
| --- | --- | --- |
| Prometheus metrics | <http://localhost:8080/metrics> | Micrometer text exposition from the API. Public in the local stack only. |
| Prometheus | <http://localhost:9090> | Scrapes `api:8080/metrics` every 15 seconds. |
| Grafana | <http://localhost:3001> | Single UI for metrics, logs, and traces. |
| Loki | <http://localhost:3100> | Log store (Promtail pushes Docker container logs). |
| Tempo | <http://localhost:3200> | Trace store/query API (OTLP ingest on `4317/4318`). |

Grafana listens on container port `3000`; it is mapped to host `3001` because
the UI already owns `3000`.

### Start and check the stack

`docker compose up --build` starts all six services. To restart only the
observability pieces:

```bash
docker compose up -d prometheus grafana
```

Verify the scrape target is healthy:

```bash
curl -fsS 'http://localhost:9090/api/v1/targets' \
  | jq '.data.activeTargets[] | {job: .labels.job, health, lastError}'
```

or open <http://localhost:9090/targets> and confirm `url-shortener-api` is
`UP`. The Grafana login comes from `.env`; the defaults are `admin` / `admin`.

If Prometheus or Grafana is not running, the API still works normally. Metrics
are collected in memory and only exported when `/metrics` is scraped.

### Generate dashboard data

```bash
bash scripts/simulate-traffic.sh --iterations 100 --failures 10
bash scripts/simulate-traffic.sh --check-metrics --force-cache-miss
```

The first run creates a few links and exercises success, 401, 400, 404, cache
hit, and cache miss paths. The second adds a real forced miss and asserts that
the expected metric families are exported. `--failures 0` skips the failure
scenarios; `--help` lists every option.

### Metric families

| Prometheus family | Key labels | Use |
| --- | --- | --- |
| `http_server_requests_total` | `method`, `route`, `status`, `outcome` | Request totals and success/failure split. |
| `http_server_request_duration_seconds` | `method`, `route`, `outcome` | Latency histogram; compute p90/p95/p99 with `histogram_quantile()`. |
| `http_server_failures_total` | `method`, `route`, `status`, `error_code`, `entity`, `reason` | Failure detail matching the API error envelope. |
| `urlshortener_cache_requests_total` | `operation`, `result` | Cache hits and misses. |
| `urlshortener_cache_failures_total` | `operation`, `exception` | Swallowed Redis errors. |
| `urlshortener_db_failures_total` | `operation`, `exception` | Database failures by persistence call. |
| `urlshortener_cleanup_runs_total` | `result` | Cleanup passes. |
| `urlshortener_cleanup_deleted_total` | — | Expired rows deleted. |
| `analytics_events_offered_total` | — | Analytics events offered to the publish queue. |
| `analytics_events_dropped_total` | `reason` | Events dropped: `queue_full`, `publish_failed`, `shutdown`, `build_failed`. |
| `analytics_queue_depth` | — | Events waiting in the publish queue. |
| `analytics_publish_errors_total` | `error_class` | Kafka publish errors. |
| `analytics_publish_seconds_bucket` | — | Publish latency histogram. |
| `analytics_api_requests_total` | `endpoint`, `outcome` | Analytics API requests (`overview`, `links`, `breakdown`, `heatmap`). |
| `analytics_api_duration_seconds_bucket` | `endpoint` | Analytics API latency histogram. |
| `analytics_worker_inserted_total`, `analytics_worker_conflicts_total`, `analytics_dlq_total`, `analytics_derive_failures_total`, `analytics_derive_last_success_timestamp` | `reason` on `analytics_dlq_total` | Analytics worker and derive job. Scraped from `analytics-worker:9464`. |
| `analytics_raw_chunks`, `analytics_raw_bytes`, `analytics_retention_failures`, `analytics_raw_retention_days` | — | Raw `analytics_events` hypertable: chunk count, total bytes, `policy_retention` failure total, configured retention days. Sampled by the worker every 60 seconds. |
| `hikaricp_connections_*` | `pool` | Hikari pool health. |
| `jvm_*`, `process_*` | various | Runtime health. |

`route` is normalized to a bounded value (`/health`, `/metrics`,
`/v1/generate`, `/v1/short-url/:id`, `/:id`, or `unmatched`). Raw paths, short
codes, URLs, and exception messages are never used as labels.

### Observability troubleshooting

| Symptom | Likely cause | Check | Action |
| --- | --- | --- | --- |
| Prometheus target `DOWN` | API not healthy, wrong target, or network mismatch | <http://localhost:9090/targets>; `curl localhost:8080/metrics` | Start the API; keep the target `api:8080` when both run in Compose. |
| Grafana has no data | Prometheus datasource not reachable or no traffic yet | Grafana **Connections → Data sources**; run the traffic script | Start Prometheus; run `scripts/simulate-traffic.sh`. |
| Dashboard missing | Provisioning volume not mounted | `docker compose logs grafana`; `docker compose config` | Restart Grafana and confirm `monitoring/grafana/*` is mounted. |
| Failure panel is empty | No failures recorded yet | `curl localhost:8080/metrics \| grep http_server_failures` | Run `scripts/simulate-traffic.sh --failures 10`. |
| Cache failure panel is flat | Redis has not failed | `docker compose stop redis`, then hit a link | Expect `urlshortener_cache_failures_total` to rise and `/health` to report `DEGRADED`. |
| DB failure counter stays zero | No database error has occurred | `docker compose stop postgres`, then hit a cache-miss redirect | DB failures should appear; restart PostgreSQL afterwards. |
| Grafana port conflict | Host `3001` is taken | `docker compose ps`; `ss -ltnp \| grep 3001` | Stop the conflicting service or change the Compose host port. |
| Log Explorer panels empty | Wrong time range/filter, or Loki unreachable | `curl -fsS localhost:3100/ready`; `docker compose logs loki promtail` | Widen the range, reset variables, and restart Loki/Promtail if either is down. |
| Logs Drilldown empty | Loki volume/pattern settings missing or logs not shipped | `docker compose exec loki cat /etc/loki/loki-config.yml`; `docker compose logs promtail` | Keep `volume_enabled`, `discover_log_levels`, and `pattern_ingester` in `monitoring/loki/loki-config.yml`; restart Loki. |
| Dashboard variable lists empty | Loki datasource unreachable or no logs in range | Grafana **Connections → Data sources → Loki → Save & test** | Start Loki and Promtail; create traffic and wait a few seconds. |
| Disk keeps growing | Retention not applied | `docker compose logs loki \| grep -i compact` | Confirm `retention_period` and `compactor.retention_enabled` in the Loki config; restart Loki. |

For production, keep `/metrics` on an internal network or protect it at the
ingress. The local stack publishes it for convenience.

## 4. Common checks

### Database

```bash
docker compose exec postgres psql -U urlshortener -d urlshortener
```

Useful queries:

```sql
-- total rows and retention window
SELECT count(*) AS rows,
       min(created_at) AS oldest,
       max(created_at) AS newest
FROM urls;

-- active vs expired
SELECT count(*) FILTER (WHERE expires_at > NOW()) AS active,
       count(*) FILTER (WHERE expires_at <= NOW()) AS expired
FROM urls;

-- size
SELECT pg_size_pretty(pg_total_relation_size('urls')) AS total_size;

-- indexes
SELECT indexname, pg_size_pretty(pg_relation_size(indexname::regclass)) AS size
FROM pg_indexes
WHERE tablename = 'urls'
ORDER BY indexname;
```

### Redis

```bash
docker compose exec redis redis-cli ping
docker compose exec redis redis-cli info memory
docker compose exec redis redis-cli config get maxmemory
docker compose exec redis redis-cli config get maxmemory-policy
docker compose exec redis redis-cli --scan --pattern 'url:*' | head
docker compose exec redis redis-cli ttl url:aB12Z9
```

`maxmemory-policy` should be `allkeys-lru`, and `maxmemory` should match
`REDIS_MAXMEMORY` (`256mb` by default).

Expected value: a positive TTL no greater than the time remaining until the
database `expires_at`.

### API

```bash
# 401 envelope
curl -i -H 'Content-Type: application/json' \
  -d '{"url":"https://example.com"}' \
  http://localhost:8080/v1/generate

# 200 + short URL
curl -s -u <username>:<password> -H 'Content-Type: application/json' \
  -d '{"url":"https://example.com"}' \
  http://localhost:8080/v1/generate | jq

# 302
curl -i http://localhost:8080/<code>
```

## 5. Failure runbook

| Symptom | Likely cause | Check | Action |
| --- | --- | --- | --- |
| `401` on generate | Wrong Basic credentials | Compare `.env` with UI credentials panel | Update credentials or `.env`; rebuild web if defaults changed. |
| `Could not reach the API` in UI | API not running / wrong URL | `curl localhost:8080/health` | Start API; check `PUBLIC_BASE_URL`. |
| CORS error in browser | UI origin not allowed | `docker compose logs api`; inspect `CORS_ALLOWED_ORIGIN` | Set to the exact UI origin and restart API. |
| `500` on generate | DB down, schema missing, collision exhaustion | API logs; `/health`; Flyway startup logs | Restore DB; inspect unique index; check collision metric. |
| Redirect returns `404` immediately | Code unknown or expired | Query `urls` by `short_code` | Check `expires_at`; check that the code was copied exactly. |
| Redirect points to wrong host | `PUBLIC_BASE_URL` wrong | `docker compose config`; API startup log | Set `PUBLIC_BASE_URL` to the browser-reachable API URL and rebuild web. |
| API starts then exits | PostgreSQL not ready / Flyway failure | `docker compose logs api postgres` | Wait for `pg_isready`; inspect migration errors. |
| Slow redirects | Redis down/slow, cache miss storm | `/health`, Redis latency, DB pool | Restore Redis; check `REDIS_TIMEOUT_MS`; scale DB/API. |
| Disk growth | Cleanup disabled/failing | API logs; expired row count | Enable cleanup; run manual cleanup; add storage. |
| Codespaces UI cannot reach API | Forwarded API port is private or stale URLs | **Ports** tab; `grep -E 'PUBLIC_BASE_URL\|CORS_ALLOWED_ORIGIN' .env` | Make ports `3000` and `8080` public, then re-run `.devcontainer/start.sh`. |
| Codespaces links point at `localhost` | `.env` was written outside Codespaces or is stale | `grep PUBLIC_BASE_URL .env` | Re-run `.devcontainer/start.sh` and rebuild `web`. |
| `port is already allocated` | Host port conflict | `ss -ltnp \| grep -E '3000\|5432\|6379\|8080'` | Stop the conflicting service or change ports in Compose. |

## 5a. Analytics pipeline runbook

Analytics records one event per link creation, redirect, and not-found hit. The
API publishes each event to Kafka (`url-events`) through a bounded in-memory
queue. The analytics worker writes raw rows to the analytics database
(TimescaleDB). A daily derive job rebuilds the aggregates the dashboard reads.
Design: [RFC-0002](./system-designs-2.md).

Redirects and link creation never wait for analytics. If Kafka, the worker, or
the analytics database is down, the API keeps serving. Events are dropped or
dead-lettered, and each one is counted.

### Components and start order

| Component | Runs in | Needs | Notes |
| --- | --- | --- | --- |
| Kafka (KRaft) | Compose: `kafka`, `kafka-init` | — | `kafka-init` creates `url-events` and `url-events.dlq`. |
| Analytics DB (TimescaleDB) | Separate instance. Not in Compose yet. | — | Never shares a pool with the main database. |
| Analytics worker | `backend/analytics-workers`, own Dockerfile. Not in Compose yet. | Kafka, analytics DB | Runs migrations and applies raw retention at start. Runs derive once a day. |
| API | Compose: `api` | Kafka (when `ANALYTICS_ENABLED=true`), analytics DB (read routes only) | Publishes events and serves `/v1/analytics/*`. |

Start order: Kafka, analytics DB, worker, API. The worker applies migrations and
the retention policy before it consumes. It exits at start if the analytics DB
is unreachable, so start it after the DB is up.

### Environment variables

Set these in `.env`. `.env.example` lists every variable with a placeholder.

| Variable | Used by | Default | Purpose |
| --- | --- | --- | --- |
| `ANALYTICS_ENABLED` | API | `false` | Turns on event publishing. |
| `ANALYTICS_VISITOR_HASH_SECRET` | API | none | Required when `ANALYTICS_ENABLED=true`. Secret. |
| `ANALYTICS_QUEUE_CAPACITY` | API | `10000` | Bounded queue size, 1 to 1,000,000. |
| `ANALYTICS_KAFKA_BOOTSTRAP` | API, worker | see `.env.example` | Broker list. |
| `ANALYTICS_KAFKA_TOPIC` | API, worker | see `.env.example` | Event topic. |
| `ANALYTICS_KAFKA_DLQ_TOPIC` | worker | see `.env.example` | Dead-letter topic. Records are kept for 30 days. |
| `ANALYTICS_KAFKA_ACKS` | API, worker | see `.env.example` | Keep `all`. |
| `ANALYTICS_KAFKA_SECURITY_PROTOCOL` | API, worker | see `.env.example` | `PLAINTEXT` locally. Production uses `SASL_SSL`, with credentials from the secret store. |
| `ANALYTICS_DB_URL` | worker, API (both required) | none | Analytics DB URL. It contains the password, so keep it in `.env` only. The API fails at startup when it is missing. |
| `ANALYTICS_ADMIN_USERNAME` | API | none | Basic auth user for `/v1/analytics/*`. Separate from `BASIC_AUTH_*`. The API fails at startup when it is missing. Compose falls back to `admin`. |
| `ANALYTICS_ADMIN_PASSWORD` | API | none | Basic auth password for `/v1/analytics/*`. Secret. The API fails at startup when it is missing. Compose falls back to `admin`. |
| `ANALYTICS_RAW_RETENTION_DAYS` | worker | `90` | Raw chunks older than this are dropped by the retention policy. |
| `ANALYTICS_WORKER_BATCH_SIZE` | worker | see `.env.example` | Records per insert batch. |
| `ANALYTICS_WORKER_MAX_DB_RETRIES` | worker | see `.env.example` | Insert retries before a batch goes to the DLQ. |
| `ANALYTICS_WORKER_RETRY_BACKOFF_MS` | worker | see `.env.example` | First retry backoff. It doubles on each retry. |
| `ANALYTICS_DERIVE_AT_UTC` | worker | `00:30` | Daily derive time, UTC. |
| `ANALYTICS_DERIVE_LOOKBACK_DAYS` | worker | `2` | Dates rebuilt per run, D-1 through D-N. Allowed: 1 to 30. |

### Dashboard access

The dashboard is the `/analytics` route of the web app. It has no link from the
shortener page, so open it by URL. Sign in with `ANALYTICS_ADMIN_USERNAME` /
`ANALYTICS_ADMIN_PASSWORD`. `BASIC_AUTH_*` credentials return `401` there.

### Check the pipeline

The worker metrics need the worker to be scraped (see [Known gaps](#known-gaps)).
Once it is, these queries answer the common questions:

```bash
# seconds since the last successful derive
curl -fsS 'http://localhost:9090/api/v1/query' \
  --data-urlencode 'query=time() - analytics_derive_last_success_timestamp' | jq '.data.result'

# dead letters per second, by reason
curl -fsS 'http://localhost:9090/api/v1/query' \
  --data-urlencode 'query=sum by (reason) (rate(analytics_dlq_total[5m]))' | jq '.data.result'

# dropped events per second, by reason (API, already scraped)
curl -fsS 'http://localhost:9090/api/v1/query' \
  --data-urlencode 'query=sum by (reason) (rate(analytics_events_dropped_total[5m]))' | jq '.data.result'
```

The analytics dashboard is at <http://localhost:3001/d/url-shortener-analytics/url-shortener-analytics-pipeline>.

### Symptoms and actions

| Symptom | Likely cause | Check | Action |
| --- | --- | --- | --- |
| Derive stale: last success older than 26 hours (`AnalyticsDeriveStale`). | A date failed (`derive failed for <date>`). Or the analytics DB is down (`derive run failed`). Or another instance holds the lock (`derive skipped: lock held by another instance`). A skipped run does not update the success gauge. | `analytics_derive_failures_total` rising. Worker logs for `derive`. `SELECT * FROM pg_locks WHERE locktype = 'advisory';` on the analytics DB. | Fix the DB or the failing date. The next scheduled run rebuilds D-1 and D-2 (see [Derive rebuild](#derive-rebuild)). For a held lock, stop the other instance or end the stale session. The lock is released when its session ends. |
| Dead letters above zero (`AnalyticsDlqNonZero`). | `reason="db_unavailable"`: the analytics DB was unreachable through every retry. `reason="invalid_event"`: the payload failed validation, usually a producer or schema mismatch. | Read the DLQ headers (see [Dead-letter queue](#dead-letter-queue)). Look at `analytics_dlq_total` by `reason`. | `db_unavailable`: restore the DB, then replay. `invalid_event`: fix the producer or schema first. Do not replay until it is fixed. |
| Retention failure (`AnalyticsRetentionFailed`): `analytics_retention_failures` rose in the last hour. Or the worker exits at start with `Failed to apply analytics raw retention policy`. | The analytics DB refused the policy change, or it is down. The retention job can also fail inside the DB. | Worker start log. Retention job status (SQL below). | Fix the DB, then restart the worker. It reapplies the policy at start. |
| Chunk count above `ANALYTICS_RAW_RETENTION_DAYS + 2` (`AnalyticsRawChunksAboveRetention`, after 1 hour). | The retention job is not dropping old chunks. | Chunk count and size (SQL below). | Check the job status and fix it. The next run drops the old chunks. |
| Analytics DB down. | Network, credentials, or a database outage. | Worker log: `analytics batch write failed after N retries, routing M events to DLQ`. | API: when `ANALYTICS_DB_URL` is set, `/v1/analytics/*` returns `500` (`900500`). When it is unset, the routes are not registered. Redirects and create are unaffected either way. Worker: batches go to the DLQ with `reason="db_unavailable"`. Restore the DB, then replay. |
| Drops rising (`analytics_events_dropped_total`). | `queue_full`: the publisher is slower than traffic. `publish_failed`: Kafka errors. `shutdown`: the process stopped. | `analytics_queue_depth` and `analytics_publish_errors_total` by `error_class`. | Check Kafka health. Raise `ANALYTICS_QUEUE_CAPACITY` if the queue is the limit. Drops never block a redirect. |

### Retention and chunk checks

Run these against the analytics DB:

```sql
-- retention policy job status for the raw table
SELECT j.job_id, s.last_run_status, s.last_successful_finish, s.total_failures
FROM timescaledb_information.jobs j
JOIN timescaledb_information.job_stats s USING (job_id)
WHERE j.proc_name = 'policy_retention' AND j.hypertable_name = 'analytics_events';

-- chunk count; expect about ANALYTICS_RAW_RETENTION_DAYS + 1
SELECT count(*) FROM timescaledb_information.chunks WHERE hypertable_name = 'analytics_events';

-- disk used by the raw table
SELECT pg_size_pretty(hypertable_size('analytics_events'));
```

### Dead-letter queue

Inspect the DLQ. In Compose, Kafka listens on `kafka:29092` inside the container:

```bash
docker compose exec -T kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server kafka:29092 --topic url-events.dlq --from-beginning \
  --property print.key=true --property print.headers=true --timeout-ms 10000
```

Each dead letter keeps the original key (`event_id`) and value. Two headers
describe it: `reason` (`invalid_event` or `db_unavailable`) and `detail` (the
error message).

The worker commits its Kafka offset after it dead-letters a batch. The DLQ is
therefore the only copy of those events, so do not delete DLQ records until
they are replayed.

Replay is manual. No replay tool exists yet.

1. Confirm the cause is fixed. For `db_unavailable`, the analytics DB must be reachable.
2. Export only the records with the header `reason=db_unavailable`.
3. Produce each record to `url-events` with the same key and value.
4. Watch `analytics_worker_inserted_total` rise and `analytics_dlq_total` stop.

Replay is safe to repeat. The raw table's primary key `(event_date, event_id)`
rejects duplicates, and they count as `analytics_worker_conflicts_total`.
Records with `invalid_event` are not replayed by this procedure. Fix the
producer or schema first, then produce them again.

### Derive rebuild

- The worker runs derive once a day at `ANALYTICS_DERIVE_AT_UTC` (00:30 UTC). It rebuilds D-1 and D-2 (`ANALYTICS_DERIVE_LOOKBACK_DAYS=2`). The D-2 pass picks up late events.
- For each date, the job deletes that date's rows in `daily_link_stats`, `daily_dim_stats`, and `daily_business_stats`, then inserts them again from the raw rows. Both steps run in one transaction. A date with no events writes no business row.
- Rerunning is safe. The same raw rows give the same aggregates. An advisory lock lets only one instance run the job. Another instance logs `derive skipped` and does not update the success gauge.
- `analytics_derive_last_success_timestamp` moves only when every rebuilt date succeeds. A failed date leaves it unchanged, so the 26-hour alert fires.
- Late events older than D-2 are not added to aggregates. They stay in the raw rows.

**Manual rebuild is not available yet.** The job runs only on its schedule.
Restarting the worker does not trigger it. Until a manual trigger exists, a
rebuild happens at the next scheduled run.

Verify one day after a run. Replace the date. The two numbers must match:

```sql
-- raw redirects for the date
SELECT count(*) FROM analytics_events
WHERE event_date = DATE '2026-12-27' AND event_type = 'link_redirected';

-- aggregate redirects for the same date
SELECT redirects FROM daily_business_stats WHERE stat_date = DATE '2026-12-27';
```

If the numbers differ, search the worker logs for `derive failed for 2026-12-27`.

### Known gaps

- Consumer lag and worker consumed count are not exported. No plan 09 item asks for them.
- There is no manual derive trigger and no DLQ replay tool.

## 6. Maintenance tasks

### Run cleanup manually

The cleanup job runs hourly by default. To force the same SQL manually:

```sql
DELETE FROM urls
WHERE id IN (
    SELECT id
    FROM urls
    WHERE expires_at <= NOW()
    ORDER BY expires_at
    LIMIT 1000
);
```

Repeat until no rows are deleted. In production, prefer the scheduled worker so
deletes stay batched and observable.

### Change the default lifetime

Set `URL_TTL_DAYS` and restart the API. Existing rows keep their original
`expires_at`; only new links use the new value.

### Change credentials

1. Update `BASIC_AUTH_USERNAME` / `BASIC_AUTH_PASSWORD` in `.env`.
2. `docker compose up -d --build api web`.
3. Update the UI credentials panel or clear the saved session values.

The web image receives the default credentials at build time. Changing `.env`
without rebuilding the web image updates the API but not the UI defaults.

### Change analytics admin credentials

1. Update `ANALYTICS_ADMIN_USERNAME` / `ANALYTICS_ADMIN_PASSWORD` in `.env`.
2. `docker compose up -d api`. The web image does not bake these values.
3. On `/analytics`, sign in with the new credentials. Clear the old saved values
   (`snip.analytics.username`, `snip.analytics.password` in session storage) if
   the panel still shows them.

### Change the public base URL

`PUBLIC_BASE_URL` is used by the API to build `short_url` and by the web build as
`VITE_API_BASE_URL`.

```bash
# example: expose the API on a different host/port
PUBLIC_BASE_URL=http://192.168.1.20:8080 docker compose up -d --build
```

The browser must be able to reach that address.

## 7. Backups and recovery

Local Compose data lives in the `pgdata` volume.

Backup:

```bash
docker compose exec -T postgres \
  pg_dump -U urlshortener -d urlshortener -Fc > urlshortener.dump
```

Restore:

```bash
cat urlshortener.dump | docker compose exec -T postgres \
  pg_restore -U urlshortener -d urlshortener --clean --if-exists
```

For production:

- Use managed PostgreSQL with point-in-time recovery.
- Keep at least 7 days of backups; 30 days if policy requires it.
- Test a restore quarterly.
- Redis is a cache and does not need backups. A cold cache only increases DB
  load.
- Store credentials in a secret manager, not in the repository.

## 8. Scaling

The API is stateless. Scale it horizontally behind a load balancer:

```text
API replicas: 3+ for availability
Hikari pool per replica: 10 (adjust to DB connection budget)
PostgreSQL: vertical first, then read replica for redirects if needed
Redis: managed/cluster with replica; allkeys-lru
```

Watch these signals before scaling:

- API CPU and request queueing.
- PostgreSQL connection saturation and slow query rate.
- Redis latency, hit ratio, and evictions.
- p99 redirect latency.
- Cache-miss rate during incidents.

If Redis is unavailable, redirect traffic goes to PostgreSQL. At 300 reads/s this
is still an indexed point lookup, but p99 will rise. Restore Redis first rather
than scaling the database blindly.

## 9. Security checklist

- [ ] Change `admin` / `admin` before exposing the service.
- [ ] Never bake production credentials into a public UI bundle. The Codespaces
      demo does this for convenience and must stay disposable.
- [ ] Terminate TLS at the edge and redirect HTTP to HTTPS.
- [ ] Keep PostgreSQL and Redis on a private network.
- [ ] Do not publish database/Redis ports in production.
- [ ] Set a Redis `maxmemory` and `allkeys-lru` policy.
- [ ] Add rate limiting for `/v1/generate` and abusive redirect traffic.
- [ ] Add phishing/malware blocklists if the service is public.
- [ ] Avoid logging full destination URLs.
- [ ] Rotate Basic credentials; prefer OAuth2/API keys for real users.
- [ ] Restrict `CORS_ALLOWED_ORIGIN` to the production UI origin.
- [ ] Set request body size limits at the edge.
- [ ] Keep `/metrics` internal or require authentication at the ingress.
- [ ] Run dependency and container image scans.

## 10. Load test plan

Use k6 or a similar tool. Two profiles:

### Baseline (literal brief)

```text
reads:  5 req/s for 10 minutes
writes: 0.1 req/s for 10 minutes
```

Assertions:

- redirect p99 < 100 ms
- generate p99 < 250 ms
- 0 unexpected 5xx

### Growth profile (implied by 15 M/month)

```text
reads:  300 req/s for 10 minutes
writes: 6 req/s for 10 minutes
```

Then spike reads to 900 req/s for 2 minutes. Watch:

- cache hit ratio
- PostgreSQL pool saturation
- Redis latency
- p99 redirect latency
- error rate

### Failure drills

1. Stop Redis. Verify redirects still return `302`, health is `DEGRADED`, and the
   cache-miss rate rises as expected.
2. Stop PostgreSQL. Verify generate returns `500` and health returns `503`.
3. Restart PostgreSQL. Verify recovery without restarting the API.
4. Disable cleanup, insert expired rows, and verify reads still return `404`.
5. Force a short-code collision (temporarily mock the generator) and verify the
   retry path.

## 11. Useful commands

```bash
# validate compose file and resolved environment
docker compose config

# rebuild everything from scratch
docker compose build --no-cache

# follow API logs only
docker compose logs -f --tail=200 api

# open a shell in the API container
docker compose exec api sh

# check the API image size
docker images | grep url-shortener

# run backend tests locally
cd backend && ./gradlew test

# build the UI locally
cd frontend && npm ci && npm run build

# end-to-end smoke test against a running API
bash scripts/smoke-test.sh http://localhost:8080

# inspect metrics and generate dashboard traffic
curl -fsS http://localhost:8080/metrics | head
bash scripts/simulate-traffic.sh --iterations 100 --failures 10

# check the Prometheus scrape target
curl -fsS 'http://localhost:9090/api/v1/targets' | jq '.data.activeTargets[].health'
```

## 12. Production checklist

- [ ] API replicas ≥ 3 across zones.
- [ ] Managed PostgreSQL with HA and PITR.
- [ ] Redis with replica, auth, and memory policy.
- [ ] Flyway migration job gated before rollout.
- [ ] Single retention worker or advisory-lock-protected cleanup.
- [ ] Structured logs with request IDs.
- [ ] Metrics and p99 alerts.
- [ ] Distributed tracing.
- [ ] WAF/rate limits and URL blocklists.
- [ ] Secrets from a manager, not environment files in git.
- [ ] Backup restore tested.
- [ ] Runbook reviewed by on-call.

## 13. GitHub Codespaces demo

The repository ships a dev container for a one-click live demo. It is useful for
reviewers, not for production traffic.

### Start

1. Open the repository on GitHub.
2. Go to **Code → Codespaces → Create codespace on main** (or use the badge in
   the README).
3. Wait for the post-start task. It builds the images and starts the full
   Compose stack.

The dev container runs Docker-in-Docker and writes a gitignored `.env` with the
current forwarded URLs:

| Variable | Value |
| --- | --- |
| `PUBLIC_BASE_URL` | `https://<codespace>-8080.<domain>` |
| `CORS_ALLOWED_ORIGIN` | `https://<codespace>-3000.<domain>` |
| `BASIC_AUTH_USERNAME` | `demo` |
| `BASIC_AUTH_PASSWORD` | random on first start |
| `ANALYTICS_ADMIN_USERNAME` | not set by `start.sh`; Compose falls back to `admin` |
| `ANALYTICS_ADMIN_PASSWORD` | not set by `start.sh`; Compose falls back to `admin` |
| `URL_TTL_DAYS` | `3` |
| `CLEANUP_INTERVAL_MINUTES` | `15` |
| `REDIS_MAXMEMORY` | `256mb` |

The post-start log prints the credentials; the UI also prefills them because they
are baked into the web build. The password is therefore public with the UI
bundle. It keeps casual visitors from writing links, but it is not a secret.

### URLs

| Service | URL |
| --- | --- |
| UI | `https://<codespace>-3000.<domain>` |
| API | `https://<codespace>-8080.<domain>` |
| Health | `https://<codespace>-8080.<domain>/health` |

Ports `3000` and `8080` are marked public in `.devcontainer/devcontainer.json`
so the browser can call the API cross-origin and the demo can be shared. If your
organization restricts public ports, change the visibility in the **Ports** tab.
Where allowed, the CLI equivalent is:

```bash
gh codespace ports visibility 3000:public 8080:public -c "$CODESPACE_NAME"
```

### Lifecycle and data

- Stop/resume keeps the containers and the `pgdata` Docker volume. Links survive.
- Data is not durable: deleting the codespace, and possibly rebuilding the dev
  container, starts with an empty database.
- Redis is deliberately ephemeral and refills from PostgreSQL.
- Links expire after 3 days; expired rows are cleaned every 15 minutes.
- The write endpoint has no rate limiting. Treat a widely shared demo as
  disposable and reset it frequently.

### Reset

```bash
bash .devcontainer/reset.sh
```

This runs `docker compose down -v` and then starts the stack again. The
credentials in `.env` are preserved. Delete `.env` first if you want a new random
password.

### Logs and commands

```bash
docker compose ps
docker compose logs -f api web
bash .devcontainer/start.sh   # re-run after a restart or config change
```

### CI

`.github/workflows/ci.yml` is separate from the Codespaces demo. It runs backend
tests, builds the UI, and boots the Compose stack on a GitHub-hosted runner for
an end-to-end smoke test:

- `GET /health` returns `200`.
- `POST /v1/generate` without auth returns `401`.
- Invalid URLs return `400`.
- A generated short URL returns `302` with the original `Location`.
- An unknown code returns `404`.

The workflow tears the stack down with `docker compose down -v`. It does not
publish a URL and does not keep state.

### Quota and cost

Codespaces is metered. Personal accounts include 120 core-hours (60 hours on a
2-core machine) and 15 GB-month of storage per month on GitHub Free, or 180
core-hours and 20 GB-month on Pro. Organization-owned repositories have no
included quota. Beyond the quota, compute is $0.18/hour on a 2-core machine and
storage is $0.07/GB-month; without a payment method, usage is blocked when the
quota runs out. See
[GitHub Codespaces billing](https://docs.github.com/en/billing/concepts/product-billing/github-codespaces).

Stop the codespace when you are done. The default idle timeout is 30 minutes,
but a shared demo can stay active and consume quota. The Docker-in-Docker dev
container uses a custom image and six containers, so it uses more storage and
compute than the static preview. Delete unused codespaces to reclaim storage.
