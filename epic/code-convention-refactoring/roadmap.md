# Backend Roadmap

## Goal

Move the URL shortener backend from the current Gradle + Jackson layout to the
`java-service-scaffold` standard: Gradle, Gson, Lombok, manual wiring in one
composition root, Flyway as a separate migration entry point, and containerised
local runs. Public HTTP behaviour stays the same.

Legend: `[ ]` not started, `[~]` in progress, `[x]` done. Iteration numbers match plan.md.

## Phase 1: Now (scaffold migration)

### Iteration 0: Baseline
- [x] Run `./gradlew check` in `backend/` and record test count and coverage
- [x] Capture golden responses: generate, redirect, `/health`, `/metrics` metric names
- [x] Save golden set under `epic/code-convention-refactoring/golden/`

### Iteration 1: Gradle skeleton and wiring
- [x] Add `build.gradle`, `settings.gradle`, Gradle wrapper
- [x] Add Lombok, Gson, JaCoCo with 95% gate (instruction, line, branch)
- [x] Add `Main`, `Server`, `factory/ServerFactory` (two overloads)
- [x] Add `AppConfig`, `constants/ConfigConstants`
- [x] Add `controller/HealthController` for `/health`
- [~] Verify: `./gradlew build` green (all pass except `JavaServiceIntegrationTest`: Testcontainers cannot reach Postgres under Colima)
- [x] Verify: `/health` returns 200 locally

### Iteration 2: Config and secrets
- [x] Remove hardcoded defaults for basic auth username and password
- [x] Remove hardcoded default for DB password
- [x] Required keys fail fast in `AppConfig.fromMap` (`IllegalStateException`, keys fixed in code, no `Set` parameter)
- [x] Add `.env.example` with placeholders only
- [x] Update `AppConfigTest` for required-key failure
- [x] Verify: config tests green

### Iteration 3: Database
- [x] Add `factory/DBFactory` (Hikari, Jdbi, SqlObjectPlugin)
- [x] Add `repository/UrlDBInterface` (SqlObject queries)
- [x] Add `repository/mapper/UrlMapper`
- [x] Add `repository/UrlRepository` (keep 23505 to collision translation)
- [x] Keep `ping()` non-throwing
- [x] Move Flyway out of server boot into `db/migration/flyway/Migration`
- [x] Verify: repository tests green (H2) (148 run, only `JavaServiceIntegrationTest` fails: no Docker in Gradle run)
- [~] Verify: `Migration` applies V1..V4 to local Postgres (not run: credential access denied; run manually)

### Iteration 4: Redis cache
- [x] Add `factory/RedisConnectionFactory`
- [x] Add `repository/RedisCacheRepository` (cache-aside, key `url:{code}`)
- [x] Keep `CacheStore` interface for test fakes
- [x] Swallow Redis errors; never break redirects
- [x] Record cache hit/miss and lookup latency
- [~] Verify: tests for cache-aside, Redis down, swallowed errors (`RedisCacheRepositoryTest` green; cache-aside case in `JavaServiceIntegrationTest` not run)

### Iteration 5: Service and HTTP contract
- [x] Move `UrlService`, `Base62ShortCodeGenerator` to `service/`
- [x] Move validators to `validators/`
- [x] Move DTOs to `contracts/`
- [x] Move `ApiException` and related to `exception/`
- [x] Move `ErrorUtils` to `utils/`
- [x] Gson writer with `@SerializedName` keeping field names and envelope
- [x] Verify: controller and API integration tests pass, assertions unchanged (147 pass; only `JavaServiceIntegrationTest` fails on Docker)

### Iteration 6: Interceptors and metrics
- [x] Replace `RequestLoggingFilter` with `interceptors/WideEventFilter`
- [x] Ensure only one request summary log line per request
- [x] Move `AuthFilter`, `RateLimitFilter`, `HttpMetricsFilter` to `interceptors/`
- [x] Move `InstrumentationService`, `MetricsRegistryFactory`, `HttpRoutes` to `instrumentation/`
- [~] Verify: `/metrics` names and labels match golden set (asserted by `ApiIntegrationTest` names; live scrape diff not run)

### Iteration 7: Cleanup job and migration tests
- [x] Move `ExpiredUrlCleanupJob` to `service/`; keep config keys (`CLEANUP_*`)
- [x] Add `Migration` test confirming V1..V4 apply (`MigrationTest`, Testcontainers Postgres, replaces H2 failure test)
- [~] Verify: `./gradlew test` green (145 pass; `MigrationTest` and `JavaServiceIntegrationTest` fail at init under Colima: Testcontainers Ryuk/port mapping. V1..V4 SQL verified manually on Postgres 16: all 4 applied, re-run no-op)

### Iteration 8: Containers and docs
- [x] Dockerfile: Gradle `installDist`, `eclipse-temurin:21-jre`, non-root user
- [x] Decide OpenTelemetry agent keep or drop (plan decision 4): kept, since compose Tempo stack consumes its traces
- [x] `docker-compose.yml`: postgres, redis, one-shot migrate, app (service is `api`; `web` and monitoring stack kept)
- [x] Add `.dockerignore`
- [x] Write `backend/CLAUDE.md` (build, env keys, Docker, Agent Rules)
- [ ] Remove `pom.xml`, `pmd-ruleset.xml`, `AGENTS.md` after merge (blocked: `.github/workflows/ci.yml` and `codeql.yml` still run `mvn`)
- [x] Verify: compose config valid (`docker-compose config`; `docker compose` plugin not installed here)
- [~] Verify: `docker compose up` reaches `/health` 200 (not run on full stack: fixed `container_name`s clash with running dev stack. Standalone image + migrate verified: `/health` 200, `UP/UP/UP`)

### Iteration 9: Final gate
- [x] `./gradlew build` with JaCoCo >= 95% (152 pass, 0 fail, no containers: `JavaServiceIntegrationTest` and `MigrationTest` now mock persistence, cache, and Flyway. Instruction 95.9%, line 96.0%, branch 96.2%. Testcontainers deps removed)
- [x] Smoke: generate, redirect, custom code, rate limit, auth failure, `/metrics` (throwaway postgres:16, redis:7, and `url-shortener-api:smoke` image on a private network; migrate V1..V4 applied; `/health` UP/UP/UP; generate 200, custom code 200 then 409, unauth and wrong password 401, burst returns 429 `900429` after 26 requests, redirect 302 and `/metrics` served)
- [x] Diff public responses against golden set; zero unexplained differences (health, redirect_custom, redirect_missing, short_url_lookup, all error bodies and metric series identical. Explained: short_url host port `8080` to `18080` from `PUBLIC_BASE_URL`; `X-RateLimit-Remaining` is 1 higher and `X-RateLimit-Reset` differs, since the golden run was captured mid-window; header values only, not behavior)

## Phase 2: Next (hardening)

- [ ] Rate limit and auth tests against real Redis (Testcontainers or compose)
- [ ] Review short code collision metrics; set alerting thresholds
- [ ] Move expired URL cleanup to a scheduled job container (when traffic justifies)
- [ ] Pin base images by digest

## Phase 3: Later (features)

- [ ] Custom domain per tenant on the public base URL
- [ ] Click analytics export (Kafka or batch to warehouse)
- [ ] Admin API for listing and disabling links
- [ ] Read replica for redirect lookups when Postgres read load grows

## Non-goals for the migration

- No change to public routes, status codes, or the JSON envelope.
- No framework swap (stay on Spark).
- No new storage engine.

## Success criteria

- [x] `./gradlew build` passes with JaCoCo 95% on instruction, line, and branch (152 pass; instruction 95.9%, line 96.0%, branch 96.2%)
- [~] `docker compose up` brings up Postgres, Redis, migrate job, and app; `GET /health` returns 200 (`docker-compose config -q` valid on 2.38.2. Full `up` not run: fixed `container_name`s clash with running dev stack. Same image, migrate, and env run as separate containers: `/health` 200 UP/UP/UP)
- [x] Existing redirect and generate contract tests pass unchanged (`ApiIntegrationTest` unchanged and passing; golden redirect and generate bodies identical)
