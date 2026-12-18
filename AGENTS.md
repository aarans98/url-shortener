# AGENTS.md

## Project map
- `backend/`: Java 17 / Maven API (Spark Java 2.9.4, JDBI SqlObject, Flyway, PostgreSQL, Redis/Jedis, Micrometer). Entry point `com.urlshortener.App`; flow is `App -> ServerFactory` (dependency wiring) `-> Server` (routes/filters). Metrics live in `com.urlshortener.metrics`; shaded jar: `backend/target/url-shortener-api.jar`.
- `frontend/`: React 18 + TypeScript + Vite UI; production image builds static assets then serves them via nginx. Main files: `frontend/src/App.tsx`, `api.ts`, `i18n.ts` (EN/ID copy), `styles.css` (light/dark CSS variables).
- `docker-compose.yml`: local stack (`postgres`, `redis`, `api`, `web`, `prometheus`, `loki`, `tempo`, `promtail`, `grafana`). `monitoring/`: Prometheus scrape config, Loki/Promtail/Tempo config, and Grafana provisioning/dashboard JSON. `scripts/smoke-test.sh`: end-to-end API smoke test; `scripts/simulate-traffic.sh`: local dashboard traffic generator.
- Dashboards (host port `3001`): API `http://localhost:3001/d/url-shortener-api/url-shortener-api-observability`, logs & traces `http://localhost:3001/d/url-shortener-logs/url-shortener-logs-and-traces`, log explorer `http://localhost:3001/d/url-shortener-log-explorer/url-shortener-log-explorer`. The log explorer dashboard is a summary/landing that deep-links into Grafana Logs Drilldown at `/a/grafana-lokiexplore-app/explore?var-ds=loki`, the bundled Kibana-style search/filter/field explorer (an app plugin, not provisionable).
- `docs/`: API contract (`api.md`), runbook (`operations.md`), design (`system-design.md`), static UI preview (`preview/index.html`).

## Commands (repo root unless noted)
- Local stack: `cp .env.example .env` then `docker compose up --build` (UI http://localhost:3000, API http://localhost:8080, Prometheus http://localhost:9090, Grafana http://localhost:3001). Health is `/health`, metrics are `/metrics`.
- Backend (from `backend/`): `mvn -B verify` runs all tests + JaCoCo and **fails below 95% instruction/branch/line** (report: `backend/target/site/jacoco/index.html`). `mvn -B test` runs tests without the coverage gate.
- Single backend test: `mvn -B test -Dtest=UrlServiceTest`; test classes end in `*Test`.
- No-Docker backend tests: `mvn -B test -Dtest='!JavaServiceIntegrationTest'`. Only `JavaServiceIntegrationTest` uses Testcontainers (real PostgreSQL + Redis); all other tests use H2 in PostgreSQL compatibility mode, so Docker is not needed for them. This subset cannot satisfy the coverage gate.
- Frontend (from `frontend/`): `npm ci`, `npm run build` (`tsc && vite build` — the only typecheck/build check; there is no lint or test script), `npm run dev` (Vite on port 3000).
- Smoke test (API must be running): `bash scripts/smoke-test.sh http://localhost:8080` (honors `BASIC_AUTH_USERNAME`, `BASIC_AUTH_PASSWORD`, `SMOKE_DESTINATION`). It also asserts `/metrics` exposes `http_server_requests_total`, covers custom code and custom expiry, and checks invalid custom input returns 400 or 409.
- Dashboard traffic (API must be running): `bash scripts/simulate-traffic.sh --iterations 100 --failures 10`; add `--check-metrics --force-cache-miss` to assert metric families and exercise a real cache miss. Local demo tool, not part of CI.
- Compose config check: `docker compose config >/dev/null`.

## Implementation notes / gotchas
- Configuration is environment-only via `AppConfig.fromEnvironment()` (defaults live in code; see `.env.example`). Compose reads root `.env`. Invalid values fail fast at startup.
- UI `VITE_*` values are baked in at frontend build time (Compose build args). Changing API base/auth/TTL requires rebuilding `web`, not just restarting it.
- API is contract-sensitive: `POST /v1/generate` requires Basic auth; redirects are public. Preserve the error envelope `{success:false,errors:[{code,entity,cause}]}` and the routes/aliases `/v1/short-url/:id` and root `/:id`.
- Custom code rules (4–64 chars, `^[A-Za-z0-9][A-Za-z0-9_-]*$`, reserved names case-insensitive) live in the backend validator, the `short_code` DB check, and `validateCustomCode` in `frontend/src/App.tsx`. Change all three together.
- Persistence has no ORM. Follow `UrlPersistence`: call `jdbi.onDemand(UrlRepository.class)` per call inside try/catch and translate failures to `RepositoryException`/`ShortCodeCollisionException`. SQL and `@RegisterRowMapper` live on the `UrlRepository` interface method. Flyway migrations in `backend/src/main/resources/db/migration` run at startup.
- Redis is cache-aside only (`url:{code}`): failures are logged and treated as cache misses, so redirects must keep working when Redis is unavailable (`/health` reports `DEGRADED`).
- Metrics are emitted only through `InstrumentationService` (`metrics/`). HTTP route labels are normalized by `HttpRoutes`; never tag raw paths, short codes, URLs, or exception messages. Failure details are recorded once at the `ApiException`/generic exception mappers, `notFound`, and `AuthFilter` (Spark `halt` bypasses the mapper). `RedisCacheStore` owns cache-failure counters; `InstrumentedCacheStore` owns hit/miss counters.
- `/metrics` is public on the API port in the local stack for Prometheus; keep it internal or protect it at the edge in production. Prometheus scrapes `api:8080` every 15s; Grafana is provisioned from `monitoring/grafana` on host port `3001`.
- Loki names the API service `api` (derived from the Compose service label) while Tempo uses `service.name=url-shortener-api`; Drilldown deep links therefore use `service/api` and trace panels use the Tempo name. Never promote per-request `request_id`/`trace_id`/`span_id` to Loki stream labels. `detected_level` is query-time only, so the Log Explorer level filter is a custom variable matched with `(?i)`. The `search` variable is a regex (default `.*`). Retention is 168h via the Loki compactor.
- Every frontend change must include an animation: tab switches, result reveals, button feedback, list enter/exit, and similar. Keep motion short, use only `transform`/`opacity`, and respect `prefers-reduced-motion`.
- When changing the React UI, keep `docs/preview/index.html` in sync: it is a standalone offline demo with an inline copy of `frontend/src/styles.css`, deployed by `.github/workflows/pages.yml`.
- `.gitattributes` forces LF in the repo; do not convert shell scripts, Dockerfiles, YAML, or JSON to CRLF.
- CI (`.github/workflows/ci.yml`) runs backend `mvn -B verify`, frontend `npm ci && npm run build`, then a Compose smoke test (`scripts/smoke-test.sh`, which now includes the `/metrics` assertion, plus `curl :3000/health`). Match these locally before pushing.

## Shell Commands
Always prefix supported CLI commands with `rtk` (e.g., `rtk git status`, `rtk git diff`, `rtk npm test`, `rtk cargo test`, `rtk grep`) to keep terminal output compact.

## Writing Guideline
When generating or revising text, write in a way that feels natural, human, and context-aware rather than formulaic or AI-like. Preserve the original meaning, but replace generic, inflated, or promotional wording with clear, specific, and factual language. Avoid vague attributions such as unnamed “experts” or “studies” unless concrete details are provided. Prefer direct, plain phrasing over abstract or filler-heavy expressions, and cut unnecessary phrases like “in order to” or “at this point in time.” Reduce excessive hedging and remove stock structures that feel templated, such as predictable intros, summaries, or “challenges/future outlook” sections unless they are genuinely required. Vary sentence length and rhythm so the prose does not sound uniform or mechanical, and add light human texture or perspective only when it fits the intended tone. Avoid overusing em dashes, and remove assistant-style artifacts like sign-offs, disclaimers, or references to being an AI. The final output should read smoothly, sound like it was written by a person, rely on concrete details over generalities, and maintain a consistent tone appropriate for the audience and purpose.

## AGENTS guidelines
1. During implementing big feature, it should be composed to roadmap.md and several phase under epic and each of phase has their own plan.md
2. roadmap.md should be concise, neat, clear and trackable for each of the phase, no more than 100 lines
3. roadmap.md for specific epic should live under that epic directory
4. plan.md should clear, direct and no more than 70 lines
5. for every done task per phase, it should check list the task in plan.md
6. for every completed phase/plan.md, it should check list in roadmap.md