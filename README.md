# URL Shortener

A complete, locally runnable URL shortener:

- **React UI** with a polished dark interface, credential panel, copy/open actions,
  and recent links.
- **Spark Java API** with Basic auth, Flyway migrations, JDBI SqlObject
  repositories (no ORM), Redis cache-aside, and PostgreSQL.
- **Local observability** with Micrometer, a Prometheus `/metrics` endpoint,
  Prometheus scraping, and provisioned Grafana dashboards.
- **Docker Compose** for the UI, API, PostgreSQL, Redis, Prometheus, and Grafana.

Short links look like `http://localhost:8080/aB12Z9` and expire 30 days after
creation (the Codespaces demo uses a shorter 3-day lifetime). Visiting a link
returns `302 Found` with the original URL in `Location`.

## Stack

| Layer | Technology |
| --- | --- |
| UI | React 18, TypeScript, Vite, nginx |
| API | Java 17, Spark Java 2.9.4 |
| Persistence | PostgreSQL 16, JDBI 3 SqlObject, HikariCP |
| Migrations | Flyway |
| Cache | Redis 7, Jedis |
| Auth | HTTP Basic |
| Metrics | Micrometer + Prometheus (`/metrics`) |
| Dashboards | Grafana (provisioned JSON dashboards) |
| Code quality | PMD (Maven, `verify`) + SonarQube/SonarCloud analysis in CI |
| Local runtime | Docker Compose |
| Live demo | GitHub Codespaces (Docker-in-Docker) |

## Architecture

```mermaid
flowchart LR
    UI["React UI<br/>:3000"] -->|"POST /v1/generate"| API["Spark API<br/>:8080"]
    U["Browser"] -->|"GET /{code}"| API
    API --> DB[("PostgreSQL<br/>:5432")]
    API -.->|"cache-aside"| R[("Redis<br/>:6379")]
    API -.->|"302 Location"| U
    API -->|"/metrics"| P["Prometheus<br/>:9090"]
    P --> G["Grafana<br/>:3001"]
```

The backend is intentionally a modular monolith:

```text
App -> Server (HTTP routes/filters)
         ^
         |
    ServerFactory (DB pool, Flyway, JDBI, Redis, services, controllers)
```

See [docs/system-design.md](docs/system-design.md) for the RFC, capacity model,
sequence diagrams, failure analysis, and trade-offs.

## Quick start

Requirements: Docker with Compose v2.

```bash
cd url-shortener
cp .env.example .env
docker compose up --build
```

Then open:

| What | Where |
| --- | --- |
| UI | <http://localhost:3000> |
| API | <http://localhost:8080> |
| Health | <http://localhost:8080/health> |
| Prometheus metrics | <http://localhost:8080/metrics> |
| Prometheus UI | <http://localhost:9090> |
| Grafana | <http://localhost:3001> (default `admin` / `admin`) |
| API dashboard | <http://localhost:3001/d/url-shortener-api/url-shortener-api-observability> |
| Logs & traces dashboard | <http://localhost:3001/d/url-shortener-logs/url-shortener-logs-and-traces> |
| Log Explorer (summary + Drilldown links) | <http://localhost:3001/d/url-shortener-log-explorer/url-shortener-log-explorer> |
| Logs Drilldown (Kibana-style explorer) | <http://localhost:3001/a/grafana-lokiexplore-app/explore?var-ds=loki> |
| Loki (logs API) | <http://localhost:3100> |
| Tempo (traces API) | <http://localhost:3200> |

The dashboard links open the provisioned dashboards directly; Grafana asks for
the credentials below on first visit. If you change `GRAFANA_PORT`, update the
port in the links too.

Default credentials: **admin / admin**. Change them in `.env` before exposing the
service outside your machine, then rebuild:

```bash
docker compose up -d --build api web
```

## UI preview

Want to see the interface without starting anything? There is a fully
self-contained, static preview at
[`docs/preview/index.html`](docs/preview/index.html). Generation, copy, the
credentials panel, recent links, and QR codes are simulated in the browser — no
API, npm, or Docker required.

- **Open locally:** double-click `docs/preview/index.html`.
- **GitHub Pages:** the included workflow deploys the preview on pushes to
  `main`. Enable **Settings → Pages → Build and deployment → Source: GitHub
  Actions** once, then visit `https://<owner>.github.io/<repo>/`.
- **Render straight from GitHub:** use
  `https://htmlpreview.github.io/?https://raw.githubusercontent.com/<owner>/<repo>/main/docs/preview/index.html`.

The preview mirrors the React component tree and contains a copy of
`frontend/src/styles.css` inline, so it works from any static host. QR codes use
`qr-code-styling` from jsDelivr, so the QR tab needs network access. Keep the
preview in sync when the UI changes.

## Run in GitHub Codespaces

The repository includes a dev container that starts the full stack inside a
codespace, with forwarded URLs wired into the API and UI automatically.

[![Open in GitHub Codespaces](https://github.com/codespaces/badge.svg)](https://codespaces.new/OWNER/REPO)

1. Push the repository to GitHub, then replace `OWNER/REPO` in the badge above.
2. Open **Code → Codespaces → Create codespace on main** (or use the badge).
3. Wait for the post-start task to build and start PostgreSQL, Redis, the API,
   and the UI.
4. Open the forwarded **URL Shortener UI** port (`3000`). The API is on the
   forwarded `8080` port.

The dev container writes a gitignored `.env` with the current codespace URLs:

| Setting | Codespaces value |
| --- | --- |
| `PUBLIC_BASE_URL` | `https://<codespace>-8080.<domain>` |
| `CORS_ALLOWED_ORIGIN` | `https://<codespace>-3000.<domain>` |
| `BASIC_AUTH_USERNAME` | `demo` |
| `BASIC_AUTH_PASSWORD` | random, generated on first start |
| `URL_TTL_DAYS` | `3` |
| `CLEANUP_INTERVAL_MINUTES` | `15` |

The generated credentials are printed in the post-start log and prefilled in the
UI. The password is embedded in the public UI bundle, so treat it as a demo
credential rather than a secret. Data survives stopping and resuming the
codespace, but it is not durable: deleting the codespace, and possibly rebuilding
the dev container, starts fresh. Reset the demo at any time:

```bash
bash .devcontainer/reset.sh
```

Ports `3000` and `8080` are marked public in `.devcontainer/devcontainer.json` so
the UI can call the API and the demo can be shared. If your organization
restricts public ports, set visibility in the **Ports** tab. This is a demo, not
production hosting: the write endpoint is public while the codespace runs, so
reset it after sharing widely and stop the codespace when you are done.

**Cost:** Codespaces is metered. Personal accounts get 120 core-hours (60 hours
on a 2-core machine) and 15 GB-month of storage per month on GitHub Free, or
180 core-hours and 20 GB-month on Pro. Organization-owned repositories get no
free quota. This dev container uses a custom image and Docker-in-Docker, so its
storage counts toward the quota. A codespace stops after 30 minutes idle by
default, but a shared demo can stay active. The GitHub Pages preview is free for
public repositories and uses no Codespaces quota. See
[GitHub Codespaces billing](https://docs.github.com/en/billing/concepts/product-billing/github-codespaces).

## Try it

1. Open <http://localhost:3000>.
2. Paste a URL such as `https://example.com/a/very/long/path`.
3. Click **Shorten**.
4. Click **Open link** or paste the generated short URL into a browser. You should
   be redirected to the original URL.
5. Stop Redis and try another link: redirects still work from PostgreSQL, and the
   UI health pill shows `Cache degraded`.

Generate with cURL:

```bash
curl -s -u <username>:<password> \
  -H 'Content-Type: application/json' \
  -d '{"url":"https://example.com/a/very/long/path"}' \
  http://localhost:8080/v1/generate | jq
```

```json
{
  "success": true,
  "data": {
    "short_url": "http://localhost:8080/aB12Z9"
  }
}
```

Redirect:

```bash
curl -i http://localhost:8080/aB12Z9
```

```http
HTTP/1.1 302 Found
Location: https://example.com/a/very/long/path
Cache-Control: no-store
```

## API summary

| Method | Path | Auth | Result |
| --- | --- | --- | --- |
| `POST` | `/v1/generate` | Basic | `200` with `short_url` |
| `GET` | `/v1/short-url/:id` | Public | `302` or `404` |
| `GET` | `/:id` | Public | Share format `{host}/{code}` |
| `GET` | `/health` | Public | `UP` / `DEGRADED` / `DOWN` |

Error envelope:

```json
{
  "success": false,
  "errors": [
    {
      "code": "900400",
      "entity": "url",
      "cause": "Invalid url format"
    }
  ]
}
```

| Code | HTTP | Meaning |
| --- | ---: | --- |
| `900400` | 400 | Invalid URL format / malformed JSON |
| `901400` | 400 | Missing mandatory field |
| `900401` | 401 | Unauthorized |
| `900404` | 404 | Not found or expired |
| `900500` | 500 | Internal error |

Full contract: [docs/api.md](docs/api.md). Machine-readable spec: [docs/openapi.yml](docs/openapi.yml).

`GET /metrics` exposes Prometheus text metrics. It is public in the local stack
for convenience; in production keep it internal or protect it at the edge.

### Postman collection (QA / API testing)

A ready-to-run Postman collection with basic positive/negative tests is included:

- Collection: [`docs/postman/url-shortener.postman_collection.json`](docs/postman/url-shortener.postman_collection.json)
- Local environment: [`docs/postman/url-shortener.local.postman_environment.json`](docs/postman/url-shortener.local.postman_environment.json)

Import both into Postman, select the **URL Shortener - Local** environment, then run the collection.  
Recommended order: run **Generate short URL (success)** first (it stores `shortCode`/`shortUrl` variables used by redirect requests). Redirect requests disable follow-redirects so the `302`/`Location`/`Cache-Control` assertions are visible.

CLI run (optional, with Newman):

```bash
npx --yes newman run docs/postman/url-shortener.postman_collection.json \
  -e docs/postman/url-shortener.local.postman_environment.json
```

## Observability

The API instruments every request with Micrometer and exports Prometheus text at
`/metrics`. Prometheus scrapes it every 15 seconds, and Grafana loads three
provisioned dashboards on first start: the API observability dashboard, the
logs & traces dashboard, and the log explorer.

Local URLs after `docker compose up --build`:

| What | Where |
| --- | --- |
| Raw metrics | <http://localhost:8080/metrics> |
| Prometheus targets | <http://localhost:9090/targets> |
| API dashboard | <http://localhost:3001/d/url-shortener-api/url-shortener-api-observability> |
| Logs & traces dashboard | <http://localhost:3001/d/url-shortener-logs/url-shortener-logs-and-traces> |
| Log Explorer (summary + Drilldown links) | <http://localhost:3001/d/url-shortener-log-explorer/url-shortener-log-explorer> |
| Logs Drilldown (Kibana-style explorer) | <http://localhost:3001/a/grafana-lokiexplore-app/explore?var-ds=loki> |
| Grafana home | <http://localhost:3001> (default `admin` / `admin`) |

The dashboard links bypass the Grafana home page. Grafana prompts for
`admin` / `admin` on first visit (or whatever is set in `.env`).

Metric families:

| Metric | Tags | Meaning |
| --- | --- | --- |
| `http.server.requests` | `method`, `route`, `status`, `outcome` | Request totals by normalized route and result. |
| `http.server.request.duration` | `method`, `route`, `status`, `outcome` | Latency histogram with Prometheus buckets. |
| `http.server.failures` | `method`, `route`, `status`, `error_code`, `entity`, `reason` | Detailed failure counts matching the API error envelope. |
| `urlshortener.cache.requests` | `operation`, `result` (`hit`/`miss`) | Cache effectiveness. |
| `urlshortener.cache.request.duration` | `operation`, `result` | Cache lookup latency. |
| `urlshortener.cache.failures` | `operation`, `exception` | Redis failures treated as cache misses. |
| `urlshortener.db.failures` | `operation`, `exception` | Database failures by persistence operation. |
| `urlshortener.cleanup.runs` | `result` (`success`/`failure`) | Expired-row cleanup passes. |
| `urlshortener.cleanup.deleted` | — | Expired rows deleted. |

Routes are normalized (`/v1/generate`, `/:id`, `/v1/short-url/:id`,
`/health`, `/metrics`, or `unmatched`). Metric tags never contain raw paths,
short codes, URLs, or exception messages, so cardinality stays bounded.

Generate traffic so the dashboard has data:

```bash
bash scripts/simulate-traffic.sh --iterations 100 --failures 10
bash scripts/simulate-traffic.sh --check-metrics --force-cache-miss
```

`--check-metrics` asserts the expected metric families exist. The script is a
local demo tool and is not part of CI.

### Log exploration

The primary log UX is the bundled **Grafana Logs Drilldown** app
(<http://localhost:3001/a/grafana-lokiexplore-app/explore?var-ds=loki>): free-text
search, add-filter, a searchable field list, hit counts and dynamic log columns,
i.e. a Kibana Discover-style view. It is an app plugin, not a provisioned
dashboard, so it is linked rather than checked in.

The provisioned **Log Explorer** dashboard
(<http://localhost:3001/d/url-shortener-log-explorer/url-shortener-log-explorer>)
is a lightweight landing page: matching-log count, log volume by level and
service, and a preview stream. Its links — and every Loki panel's
**⋮ → Open in Grafana Logs Drilldown** action — open Drilldown with the current
time range.

Dashboard filters (`service`, `level`, `container`, `search`) scope the summary
panels only. Use Drilldown for ad-hoc filters, field discovery and selectable
columns. The dashboard search box is a case-insensitive **regex**, not a literal:
`timeout|refused` works, but regex metacharacters must be escaped. It defaults to
1 hour and the preview stream caps at 500 lines. Loki retains 7 days of logs.

Filters, field selections and the time range live in Drilldown's URL, and the
dashboard filters live in the dashboard URL, so both views are shareable "saved
searches":

```text
# API logs in the last 6 hours (Logs Drilldown)
http://localhost:3001/a/grafana-lokiexplore-app/explore/service/api/logs?var-ds=loki&from=now-6h&to=now

# API errors in the last 6 hours (dashboard summary)
http://localhost:3001/d/url-shortener-log-explorer/url-shortener-log-explorer?var-service=api&var-level=ERROR&from=now-6h&to=now

# case-insensitive regex search over the last day (dashboard summary)
http://localhost:3001/d/url-shortener-log-explorer/url-shortener-log-explorer?var-search=timeout%7Crefused&from=now-24h&to=now
```

Loki labels the API as `api` (from the Compose service label) while Tempo uses
`service.name=url-shortener-api`; the Drilldown links and trace panel account for
the difference.

## Project layout

```text
url-shortener/
├── .devcontainer/
│   ├── devcontainer.json                # Codespaces/Docker-in-Docker environment
│   ├── start.sh                         # writes Codespaces .env and starts the stack
│   ├── reset.sh                         # wipes demo data and restarts
│   └── README.md                        # Codespaces demo notes
├── .github/
│   └── workflows/
│       ├── ci.yml                       # backend tests, UI build, Docker smoke test
│       └── pages.yml                    # deploys the static UI preview to Pages
├── backend/
│   ├── src/main/java/com/urlshortener/
│   │   ├── App.java                     # entry point
│   │   ├── Server.java                  # Spark routes and filters
│   │   ├── config/AppConfig.java        # environment configuration
│   │   ├── controller/                  # HTTP controllers
│   │   ├── filter/AuthFilter.java       # Basic auth for writes
│   │   ├── metrics/                     # Micrometer registry, HTTP filters, route normalization
│   │   ├── service/                     # business services + short-code generator
│   │   ├── repository/                  # JDBI SqlObject + persistence gateway
│   │   │   └── cache/                   # CacheStore, Redis adapter, instrumented decorator
│   │   ├── model/                       # records and API/domain exceptions
│   │   ├── validator/                   # URL and short-code validators
│   │   ├── util/                        # JSON, error factories and HTTP error writer
│   │   └── server/ServerFactory.java    # composition root
│   ├── src/main/resources/db/migration/ # Flyway SQL
│   ├── src/test/                        # unit, repository, API integration tests
│   └── Dockerfile
├── frontend/
│   ├── src/                             # React UI
│   ├── nginx.conf
│   └── Dockerfile
├── docs/
│   ├── preview/
│   │   └── index.html                   # self-contained static UI preview
│   ├── system-design.md                 # RFC, diagrams, capacity, trade-offs
│   ├── api.md                           # API contract
│   └── operations.md                    # runbook, failure drills, observability, scaling
├── monitoring/
│   ├── prometheus.yml                   # scrape config for api:8080/metrics
│   └── grafana/
│       ├── provisioning/                # datasource and dashboard providers
│       └── dashboards/                  # provisioned API and logs/traces dashboards
├── scripts/
│   ├── smoke-test.sh                    # reusable API end-to-end smoke test
│   └── simulate-traffic.sh              # local traffic generator for the dashboard
├── docker-compose.yml
├── .gitattributes                       # forces LF line endings
├── .env.example
└── README.md
```

## Local development without Docker for the API/UI

The easiest path is still Docker. If you want live reload for the Java service
and the React app, start only the infrastructure:

```bash
docker compose up -d postgres redis
```

API:

```bash
cd backend
mvn package
java -jar target/url-shortener-api.jar
```

Or run `com.urlshortener.App` from your IDE. The default configuration points at
`localhost:5432` (PostgreSQL) and `localhost:6379` (Redis), with
`PUBLIC_BASE_URL=http://localhost:8080`.

UI:

```bash
cd frontend
npm ci
npm run dev
```

The Vite dev server runs on <http://localhost:3000> and calls
`VITE_API_BASE_URL` (default `http://localhost:8080`).

### Run tests

```bash
cd backend
mvn verify
```

The suite includes:

- Base62 generation, URL/code validation, configuration and utility unit tests.
- Service tests for collision retries, cache hit/miss behaviour and cleanup
  batching.
- Metrics tests for the instrumentation helpers, route normalization, and the
  Prometheus registry.
- JDBI repository tests against H2 in PostgreSQL compatibility mode.
- A fast Spark API test that starts the real HTTP server on port `18080` with
  H2 and an in-memory cache, covering auth, generate, redirect, expiry, CORS,
  validation errors, `/metrics`, and request/failure instrumentation.
- An end-to-end test that starts the real composition root against PostgreSQL
  and Redis Testcontainers, exercising Flyway, JDBI, Redis cache-aside, the
  health endpoint and HTTP redirects. Docker is required for these tests.

`mvn verify` also runs JaCoCo and **fails below 95% instruction, branch or line
coverage**. The HTML report is written to `backend/target/site/jacoco/index.html`.
Current result: **94 tests passing**, with 98.8% instruction, 98.0% branch and
98.5% line coverage.

If Docker is not available, run only the fast H2-based tests with
`mvn test -Dtest='!JavaServiceIntegrationTest'`; the coverage gate needs the
container-backed integration tests and is enforced during `verify`.

Build the UI:

```bash
cd frontend
npm run build
```

### Continuous integration

`.github/workflows/ci.yml` runs on pushes and pull requests:

- backend unit and container-backed integration tests with a 95%
  instruction/branch/line JaCoCo gate (`mvn -B verify`), plus the coverage
  report uploaded as a build artifact,
- frontend production build (`npm ci && npm run build`),
- a Docker Compose smoke test covering health, auth, URL validation, generation,
  redirect, and 404 handling.

Run the same API smoke test against a local stack:

```bash
bash scripts/smoke-test.sh
```

## Configuration

All backend configuration is environment-driven. See
[docs/system-design.md#appendix-a-configuration](docs/system-design.md#appendix-a-configuration)
for the full table.

Important values:

| Variable | Default | Notes |
| --- | --- | --- |
| `BASIC_AUTH_USERNAME` | `admin` | Write endpoint user. |
| `BASIC_AUTH_PASSWORD` | `admin` | Change in production. |
| `PUBLIC_BASE_URL` | `http://localhost:8080` | Used to build `short_url`; must be browser-reachable. |
| `CORS_ALLOWED_ORIGIN` | `http://localhost:3000` | UI origin. |
| `URL_TTL_DAYS` | `30` | Default lifetime. The Codespaces demo uses `3`. |
| `CLEANUP_INTERVAL_MINUTES` | `60` | Expired-row cleanup period. Codespaces uses `15`. |
| `REDIS_TIMEOUT_MS` | `250` | Bounds cache degradation. |
| `REDIS_MAXMEMORY` | `256mb` | Compose Redis cap with `allkeys-lru`. |
| `DB_POOL_SIZE` | `10` | Hikari pool per API replica. |

## Design notes

### Repository pattern without an ORM

`UrlRepository` is a JDBI SqlObject interface. Each method declares its SQL and
its row mapper:

```java
@SqlQuery("""
        SELECT id, short_code, actual_url, created_at, expires_at
        FROM urls
        WHERE short_code = :shortCode
          AND expires_at > NOW()
        """)
@RegisterRowMapper(UrlRowMapper.class)
Optional<UrlRecord> findActiveByShortCode(@Bind("shortCode") String shortCode);
```

`UrlPersistence` wraps each call in the requested shape:

```java
try {
    UrlRepository repository = jdbi.onDemand(UrlRepository.class);
    return repository.findActiveByShortCode(shortCode);
} catch (Exception exception) {
    throw new RepositoryException("Failed to find active short url", exception);
}
```

### Short codes and collisions

- Base62, 6 characters: `62^6 = 56,800,235,584` possible codes.
- Random `SecureRandom` generation avoids exposing sequential IDs.
- A unique index on `urls.short_code` is the correctness guard.
- A collision (`SQLSTATE 23505`) triggers a retry, up to 5 attempts.
- At 15.5 M active links, a new code has roughly a 1 in 3,665 chance of
  colliding; retries make failure vanishingly unlikely.

### Expiry and cache

- `expires_at` defaults to `created_at + URL_TTL_DAYS` (30 days). A request may
  set a custom `expires_at` that is in the future and at most 30 days ahead.
- Redirect queries use `expires_at > NOW()`.
- Redis key `url:{code}` holds the destination and has a TTL equal to the
  remaining lifetime.
- Cache misses are filled from PostgreSQL.
- Redis failures are logged and treated as misses; redirects keep working.
- Redirects send `Cache-Control: no-store` so browsers do not keep a stale
  destination past expiry.

### Requirement interpretation

The brief says "read 300 rpm" but its own `518,400/day` formula implies **6
writes/second** (and therefore ~300 reads/second at 50:1). The design is sized
for the larger interpretation so it is safe either way. See
[§4.3 of the RFC](docs/system-design.md#43-requirement-reconciliation).

The brief also says "p99 -> 10000ms" while asking for very low latency. The
implementation targets **p99 ≤ 100 ms** for redirects; 10 seconds is treated as a
hard ceiling, not a goal.

## Security

- Basic auth is compared in constant time.
- Only absolute `http`/`https` URLs are accepted; `javascript:`, `data:`, and
  user-info URLs are rejected.
- The UI keeps credentials in `sessionStorage` for the local demo. Production
  should use a backend-for-frontend or OAuth so the browser never holds
  long-lived Basic credentials. The Codespaces demo bakes its generated password
  into the public UI bundle for convenience, so it is not a secret.
- Change the default password and put TLS in front of the API before exposing it.
- `/v1/generate` has no rate limiting in v1; add it at the edge for a public
  deployment.

## Troubleshooting

| Problem | Fix |
| --- | --- |
| UI cannot reach API | Check `PUBLIC_BASE_URL` / `VITE_API_BASE_URL`; run `curl localhost:8080/health`. |
| `401` on generate | Check the credentials panel and `.env`; rebuild `web` if UI defaults changed. |
| CORS error | Set `CORS_ALLOWED_ORIGIN` to the exact UI origin and restart the API. |
| Port already allocated | Stop the conflicting service or edit the ports in `docker-compose.yml`. |
| API exits at startup | Check `docker compose logs api`; PostgreSQL must be healthy for Flyway. |
| Link opens the wrong host | `PUBLIC_BASE_URL` must be the address the browser can reach. |
| Codespaces UI cannot reach the API | Both forwarded ports must be public; check the **Ports** tab and `.devcontainer/start.sh` output. |
| Codespaces links point at `localhost` | Re-run `bash .devcontainer/start.sh` so `.env` picks up the forwarded URLs, then rebuild. |
| Log Explorer panels are empty | No matching logs in range, filters too narrow, or Loki unreachable | Widen the time range and reset variables; `curl localhost:3100/ready`; `docker compose logs loki promtail`. |
| Logs Drilldown is empty | Loki volume/pattern settings missing or Promtail has shipped nothing | Confirm `volume_enabled`, `discover_log_levels`, and `pattern_ingester` in `monitoring/loki/loki-config.yml`; restart Loki; check `docker compose logs promtail`. |
| Dashboard variable lists are empty | Loki datasource unreachable or no logs yet | Grafana **Connections → Data sources → Loki → Save & test**; generate logs, then wait a few seconds. |

More: [docs/operations.md](docs/operations.md).

## Publish to GitHub

This folder is ready to push. Create an empty repository on GitHub (public, or
private with GitHub Pro/Team if you want Pages), then:

```bash
cd url-shortener
git init -b main          # skip if the folder is already a repository
git config user.name "Your Name"
git config user.email "you@example.com"
git add .
git commit -m "Initial URL shortener implementation"
git remote add origin https://github.com/<owner>/<repo>.git
git push -u origin main
```

With the GitHub CLI:

```bash
gh repo create <owner>/<repo> --public --source=. --remote=origin --push
# Optional: enable the Pages workflow source
gh api --method POST "repos/<owner>/<repo>/pages" -f build_type=workflow
```

After the first push:

1. Replace `OWNER/REPO` in the Codespaces badge with your repository.
2. Enable **Settings → Pages → Build and deployment → Source: GitHub Actions**
   to publish the static preview. The `Deploy UI preview` workflow then publishes
   `docs/preview` at `https://<owner>.github.io/<repo>/`. If the first run fails
   because Pages is not enabled yet, enable it and re-run the workflow.
3. Open **Code → Codespaces → Create codespace on main** for the live demo. The
   first build takes several minutes; the post-start log prints the demo URL and
   credentials.
4. Check the **Actions** tab for the `CI` and `Deploy UI preview` results.

The root `.env` is gitignored and must not be committed; the repository only
ships `.env.example`. The Codespaces script creates its own `.env` at runtime
with a random password.

## Documentation

- [UI preview](docs/preview/index.html)
- [Codespaces demo notes](.devcontainer/README.md)
- [System design RFC](docs/system-design.md)
- [API contract](docs/api.md)
- [Operations runbook](docs/operations.md)
