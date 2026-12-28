# URL Shortener

Locally runnable URL shortener with a React UI, a Java API, and a click-analytics pipeline.
Short links look like `http://localhost:8080/aB12Z9`, expire after 30 days by default, and
redirect with `302 Found`.

## Table of contents

- [Stack](#stack)
- [Architecture](#architecture)
- [Quick start](#quick-start)
- [API](#api)
- [Analytics](#analytics)
- [Observability](#observability)
- [Configuration](#configuration)
- [Development and tests](#development-and-tests)
- [Demos](#demos)
- [Security](#security)
- [Troubleshooting](#troubleshooting)
- [Documentation](#documentation)

## Stack

| Layer | Technology |
| --- | --- |
| UI | React 18, TypeScript, Vite, nginx |
| API | Java 21, Spark Java, JDBI 3, HikariCP, Flyway, Jedis |
| Storage | PostgreSQL 16, Redis 7, TimescaleDB (analytics) |
| Events | Kafka 3.8 (KRaft) |
| Observability | Micrometer and Prometheus, Loki and Promtail, Tempo, Grafana |
| Runtime | Docker Compose |

## Architecture

```mermaid
flowchart LR
    Visitor["Visitor"] -->|"GET /{code}"| API["Spark API<br/>:8080"]
    Creator["Creator / UI<br/>:3000"] -->|"POST /v1/generate"| API
    Admin["Admin"] -->|"GET /v1/analytics/*"| API
    API --> PG[("PostgreSQL<br/>urls")]
    API -.->|"cache-aside"| R[("Redis")]
    API -->|"link events"| K["Kafka<br/>url-events"]
    K --> W["Analytics worker"]
    W -->|"write, dedupe"| TS[("TimescaleDB<br/>analytics")]
    W -.->|"failed events"| DLQ["Kafka<br/>url-events.dlq"]
    API -->|"read stats"| TS
    API -->|"/metrics"| P["Prometheus"]
    W -->|":9464"| P
    API -->|"stdout logs"| PT["Promtail"] --> L["Loki"]
    API -->|"OTLP traces"| T["Tempo"]
    P --> G["Grafana<br/>:3001"]
    L --> G
    T --> G
```

| Service | Role |
| --- | --- |
| `web` | Serves the React UI and the `/analytics` page. |
| `api` | Creates and resolves links, publishes link events, serves the admin analytics API. |
| `migrate` | One-shot Flyway run before `api` starts. |
| `postgres` | Source of truth for links and idempotency keys. |
| `redis` | Optional redirect cache. |
| `kafka`, `kafka-init` | Event bus. `kafka-init` creates `url-events` and `url-events.dlq`. |
| `analytics-db` | TimescaleDB for raw events and daily aggregates. |
| `analytics-worker` | Consumes events, writes them, routes failures to the DLQ, runs the daily derive job. |
| `prometheus`, `loki`, `promtail`, `tempo`, `grafana` | Metrics, logs, traces, dashboards. |

Code layout:

| Path | Contents |
| --- | --- |
| `backend/src/main` | API: controllers, filters, services, JDBI repositories, Redis cache, metrics. |
| `backend/shared-events` | Link event schema shared by the API and the worker. |
| `backend/analytics-workers` | Worker: Kafka consumer, batch writer, DLQ, derive job, metrics endpoint. |
| `frontend/` | React UI. |
| `monitoring/` | Prometheus, Loki, Promtail, Tempo, and Grafana config and dashboards. |

Design rules:

- Redirects never wait on Redis or analytics. A Redis error counts as a cache miss.
- Link events go through a bounded in-memory queue. When the queue is full, the event is dropped and counted.
- Expiry is checked on every read (`expires_at > NOW()`). The cleanup job only deletes rows.
- Worker writes are idempotent (`ON CONFLICT DO NOTHING`), so redelivered events do not double count.
- Generated short codes are random Base62 from `SecureRandom`. Custom codes are allowed. A unique index on `short_code` is the correctness guard.

Request flows:

- **Create:** rate limit, Basic auth, URL validation, insert (retry on code collision), cache write, `200` with `short_url`.
- **Redirect:** Redis, then PostgreSQL on a miss, then `302` with `Cache-Control: no-store`. A link event is queued.

## Quick start

Requirements: Docker with Compose v2.

```bash
cp .env.example .env
# Replace the CHANGE_ME placeholders in .env
docker compose up --build
```

| What | URL |
| --- | --- |
| UI | <http://localhost:3000> |
| Analytics page (admin login) | <http://localhost:3000/analytics> |
| API health | <http://localhost:8080/health> |
| Prometheus | <http://localhost:9090> |
| Grafana (default `admin` / `admin`) | <http://localhost:3001> |

The write endpoint and the analytics page use separate logins, `BASIC_AUTH_*` and
`ANALYTICS_ADMIN_*`. After changing UI defaults, rebuild the web container with
`docker compose up -d --build api web`.

### Try it

1. Open <http://localhost:3000>, paste `https://example.com/a/very/long/path`, and click **Shorten**.
2. Open the short link. It redirects to the original URL.
3. Stop Redis (`docker compose stop redis`) and open another link. It still redirects, and the UI health pill shows `Cache degraded`.

```bash
curl -s -u <username>:<password> \
  -H 'Content-Type: application/json' \
  -d '{"url":"https://example.com/a/very/long/path"}' \
  http://localhost:8080/v1/generate | jq

curl -i http://localhost:8080/aB12Z9   # 302 Found, Location: https://example.com/a/very/long/path
```

## API

| Method | Path | Auth | Result |
| --- | --- | --- | --- |
| `POST` | `/v1/generate` | Basic | `200` with `short_url`. Body: `url`, optional `custom_code` and `expires_at`. |
| `GET` | `/{code}`, `/v1/short-url/{code}` | Public | `302` or `404`. |
| `GET` | `/health` | Public | `200` with `UP` or `DEGRADED`, `503` with `DOWN`. |
| `GET` | `/metrics` | Public | Prometheus text. |
| `GET` | `/v1/analytics/{overview,links,breakdown,heatmap}` | Analytics admin | Click statistics. |

Errors use one envelope: `{"success": false, "errors": [{"code", "entity", "cause"}]}`.
Full contract and error codes are in [docs/api.md](docs/api.md). The OpenAPI spec is
[docs/openapi.yml](docs/openapi.yml).

## Analytics

Every link create, redirect, and miss emits one event. The API queues events and
publishes them to Kafka. The worker writes them to TimescaleDB and rebuilds daily
aggregates. Admins read the results on `/analytics`, through the admin API, or in Grafana.

Analytics is off by default. To turn it on:

1. Set `ANALYTICS_ENABLED=true` and a non-empty `ANALYTICS_VISITOR_HASH_SECRET` in `.env`.
2. Run `docker compose up -d --build`.
3. Open <http://localhost:3000/analytics> and sign in with `ANALYTICS_ADMIN_*`.

Worker behavior:

- Failed events go to the `url-events.dlq` topic.
- The derive job runs daily at `ANALYTICS_DERIVE_AT_UTC` (default `00:30`) and recomputes the last `ANALYTICS_DERIVE_LOOKBACK_DAYS` days (default 2).
- Raw events are kept for `ANALYTICS_RAW_RETENTION_DAYS` (default 90).

Admin access, the runbook, and failure drills are in [docs/operations.md](docs/operations.md).

## Observability

- Prometheus scrapes the API `/metrics` and the worker on port 9464 every 15 seconds. Analytics alert rules are in `monitoring/prometheus/rules/analytics-alerts.yml`.
- Promtail ships container logs to Loki. The API exports traces to Tempo over OTLP gRPC.
- Metric names and tags are in [docs/operations.md](docs/operations.md).

| Dashboard | Path on <http://localhost:3001> |
| --- | --- |
| API observability | `/d/url-shortener-api/url-shortener-api-observability` |
| Logs and traces | `/d/url-shortener-logs/url-shortener-logs-and-traces` |
| Log explorer | `/d/url-shortener-log-explorer/url-shortener-log-explorer` |
| Analytics pipeline | `/d/url-shortener-analytics/url-shortener-analytics-pipeline` |
| Logs Drilldown | `/a/grafana-lokiexplore-app/explore?var-ds=loki` |

Generate traffic so the dashboards have data:

```bash
bash scripts/simulate-traffic.sh --iterations 100 --failures 10
```

## Configuration

Every variable and its default is in [`.env.example`](.env.example). The most important ones:

| Variable | Default | Notes |
| --- | --- | --- |
| `BASIC_AUTH_USERNAME` / `BASIC_AUTH_PASSWORD` | `admin` / `admin` | Login for `POST /v1/generate`. |
| `ANALYTICS_ADMIN_USERNAME` / `ANALYTICS_ADMIN_PASSWORD` | `admin` / `admin` | Login for `/analytics`. The API does not start without them. |
| `PUBLIC_BASE_URL` | `http://localhost:8080` | Builds `short_url`. Must be reachable from the browser. |
| `CORS_ALLOWED_ORIGIN` | `http://localhost:3000` | UI origin. |
| `URL_TTL_DAYS` | `30` | Link lifetime. The Codespaces demo uses `3`. |
| `REDIS_TIMEOUT_MS` | `250` | Bounds cache degradation. |
| `ANALYTICS_ENABLED` | `false` | Publishes link events to Kafka. |
| `ANALYTICS_VISITOR_HASH_SECRET` | empty | Required when analytics is enabled. |
| `CLEANUP_INTERVAL_MINUTES` | `60` | Expired-row cleanup period. |

## Development and tests

Run the API and UI outside Docker with live reload. Start only the infrastructure first:

```bash
docker compose up -d postgres redis
```

```bash
cd backend && ./gradlew run          # API on :8080
cd frontend && npm ci && npm run dev # UI on :3000
```

```bash
cd backend && ./gradlew check        # unit and Testcontainers tests; Docker required; JaCoCo gate at 95%
cd backend && ./gradlew test         # fast H2-based tests only
cd frontend && npm test && npm run build
```

CI runs actionlint, gitleaks, hadolint, the backend tests with the coverage gate, the
frontend build, SonarCloud, and a Compose smoke test (`scripts/smoke-test.sh`).

## Demos

### UI preview

[`docs/preview/index.html`](docs/preview/index.html) is a standalone, offline copy of the UI.
Open it in a browser. Generation, copy, the credentials panel, recent links, and QR codes are
simulated, so no API, npm, or Docker is needed. The `pages.yml` workflow publishes it to
GitHub Pages on pushes to `main`.

### GitHub Codespaces

[![Open in GitHub Codespaces](https://github.com/codespaces/badge.svg)](https://codespaces.new/aarans98/url-shortener)

- The dev container starts the full stack with a random demo password, printed in the post-start log.
- Ports `3000` and `8080` are public. Data is not durable. Reset it with `bash .devcontainer/reset.sh`.
- Codespaces is metered. Stop the codespace when you are done. See [GitHub Codespaces billing](https://docs.github.com/en/billing/concepts/product-billing/github-codespaces).

## Security

- Basic auth is compared in constant time.
- Only absolute `http` and `https` URLs are accepted. User-info URLs, `javascript:`, and `data:` are rejected.
- The UI keeps Basic credentials in `sessionStorage`. This is fine for a local demo. Production should use a backend-for-frontend or OAuth.
- The Codespaces password is embedded in the public UI bundle, so treat it as a demo credential, not a secret.
- Before exposing the service: replace every `CHANGE_ME`, put TLS in front of the API, keep `/metrics` internal, and add rate limiting at the edge. The built-in rate limit is in memory and per API instance.

## Troubleshooting

| Problem | Fix |
| --- | --- |
| UI cannot reach API | Check `PUBLIC_BASE_URL` and `VITE_API_BASE_URL`. Run `curl localhost:8080/health`. |
| `401` on generate or `/analytics` | Check `BASIC_AUTH_*` or `ANALYTICS_ADMIN_*` in `.env`. Rebuild `web` if UI defaults changed. |
| CORS error | Set `CORS_ALLOWED_ORIGIN` to the exact UI origin and restart `api`. |
| API exits at startup | Run `docker compose logs api`. PostgreSQL must be healthy for Flyway, and `ANALYTICS_ADMIN_*` must be set. |
| `/analytics` shows no data | Check `ANALYTICS_ENABLED`, then `docker compose logs analytics-worker`. |
| Port already allocated | Stop the conflicting service, or change the port in `.env` or `docker-compose.yml`. |
| Link opens the wrong host | `PUBLIC_BASE_URL` must be the address the browser can reach. |

## Documentation

| File | Content |
| --- | --- |
| [docs/api.md](docs/api.md) | API contract, error codes, analytics access |
| [docs/openapi.yml](docs/openapi.yml) | OpenAPI spec |
| [docs/system-design.md](docs/system-design.md) | RFC: capacity model, failure analysis, trade-offs |
| [docs/operations.md](docs/operations.md) | Runbook, failure drills, metrics, scaling |
| [docs/postman/](docs/postman/) | Postman collection and local environment for API QA |
| [.devcontainer/README.md](.devcontainer/README.md) | Codespaces demo notes |
