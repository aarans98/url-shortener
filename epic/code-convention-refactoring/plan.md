# Backend Scaffold Migration Plan

Target: `java-service-scaffold` layout. Baseline: current Gradle project in `backend/`.
Each iteration ends green before the next starts.

## Decisions needed before Iteration 1

1. Base package: keep `com.urlshortener` (default) or move to `com.example.service`.
2. Env var names: keep current names (default) or switch to scaffold `DB_HOST`/`DB_PORT`/`DB_NAME`.
3. Tests: scaffold adds Mockito; current AGENTS.md forbids it. Default: add Mockito, keep H2 for repository tests.
4. OpenTelemetry agent in Dockerfile: keep (default) or drop.
5. Java 17 -> 21 (default: upgrade).
6. PMD and Sonar config: drop PMD (default), keep JaCoCo.
7. Existing `AGENTS.md`: merge into `CLAUDE.md`, then delete (default).

## Must not change

- Routes: `POST /v1/generate`, `GET /v1/short-url/:id`, `GET /:id`, `GET /health`, `GET /metrics`, `OPTIONS /*`.
- Redirects: `302` with `Cache-Control: no-store`.
- Envelope: `{success:true,data:{short_url}}` and `{success:false,errors:[{code,entity,cause}]}`.
- Health: `DEGRADED` (200) when Redis down; `DOWN` (503) when DB down.
- Cache failures never break redirects.
- Migrations V1..V4 unchanged.

## Mapping (current -> scaffold)

| Current | Target |
|---|---|
| `App`, `Server` | `Main`, `Server` |
| `server/ServerFactory` | `factory/ServerFactory` (two overloads) |
| `server/ErrorHandler`, `model/*Exception` | `exception/*` |
| `config/AppConfig` | `AppConfig` + `constants/ConfigConstants` |
| `api/dto/*` | `contracts/*` |
| `controller/*`, `service/*`, `validator/*` | same names, `validators/` |
| `util/*`, `JsonUtils` | `utils/*` (Gson) |
| `factory/DataSourceFactory`, `RedisPoolFactory` | `factory/DBFactory`, `factory/RedisConnectionFactory` |
| `repository/UrlRepository`, `UrlPersistence`, `UrlRowMapper` | `UrlDBInterface`, `UrlRepository`, `mapper/UrlMapper` |
| `repository/cache/RedisCacheStore` | `repository/RedisCacheRepository` |
| `filter/*`, `metrics/HttpMetricsFilter` | `interceptors/*` |
| `logging/RequestLoggingFilter` | `interceptors/WideEventFilter` (replaces it) |
| `metrics/*` | `instrumentation/*` |
| `db/migration/*.sql` | unchanged, plus `db/migration/flyway/Migration` |

## Iterations

### 0. Baseline
- Run `./gradlew check`. Record test count and coverage here.
- Capture golden responses (generate, redirect, health, metrics names).

Baseline result (2026-12-25):
- `./gradlew check`: 147 tests. 146 pass. `JavaServiceIntegrationTest` errors when Docker daemon is down (Testcontainers). With it excluded (`-Dtest='!JavaServiceIntegrationTest'`): 146 pass.
- JaCoCo (excluding that test): instructions 92.67%, branch 95.41%, line 92.78%. Gate 95% fails on instruction and line.
- Golden set: `golden/` (`capture.sh` + captured responses). Run `capture.sh` against a fresh DB: it creates custom code `golden1`, and a second run gets 409 for that step.
- Baseline DB used: compose `postgres`/`redis` on host ports 55432/56379 (5432/6379 are taken on the host).

### 1. Gradle skeleton and wiring
- Add `build.gradle`, `settings.gradle`, wrapper, Lombok, Gson, JaCoCo 95%.
- Add `Main`, `Server`, `ServerFactory`, `AppConfig`, `ConfigConstants`, `/health`.
- Verify: `./gradlew build` green; `/health` returns 200 locally.

### 2. Config and secrets
- Remove hardcoded defaults for basic auth and DB password. Use `AppConfig.fromEnv(Set.of(...))`.
- Add `.env.example` with placeholders only.
- Verify: `AppConfigTest` covers required-key failure.

### 3. Database
- Add `DBFactory`, `UrlDBInterface`, `UrlMapper`, `UrlRepository` (keep 23505 translation, `ping()` never throws).
- Move Flyway to `db/migration/flyway/Migration`, out of server boot.
- Verify: repository tests green; `Migration` applies V1..V4 to local Postgres.

### 4. Redis cache
- Add `RedisConnectionFactory`, `RedisCacheRepository`; keep `CacheStore` interface for fakes.
- Swallow Redis errors; record hit/miss and latency.
- Verify: cache-aside, Redis-down, and swallowed-error tests green.

### 5. Service and HTTP contract
- Move `UrlService`, `Base62ShortCodeGenerator`, validators, DTOs, `ApiException`, `ErrorUtils`.
- Gson with `@SerializedName` to keep field names and envelope.
- Verify: controller and API integration tests pass with unchanged assertions.

### 6. Interceptors and metrics
- Replace `RequestLoggingFilter` with `WideEventFilter` (one line per request, correlation ID).
- Move `AuthFilter`, `RateLimitFilter`, `HttpMetricsFilter`, `InstrumentationService`, `MetricsRegistryFactory`, `HttpRoutes`.
- Verify: `/metrics` names and labels match Iteration 0 snapshot.

### 7. Cleanup job and migration tests
- Move `ExpiredUrlCleanupJob` to `service/`.
- Add `Migration` test confirming V1..V4 apply.
- Verify: `./gradlew test` green.

### 8. Containers and docs
- Dockerfile: Gradle `installDist`, `eclipse-temurin:21-jre`, non-root, `bin/<app>`.
- `docker-compose.yml`: postgres, redis, one-shot migrate, app. `.dockerignore`, `.env.example`.
- Write `CLAUDE.md` (build, env keys, Docker, Agent Rules). Remove `pom.xml`, `pmd-ruleset.xml`, `AGENTS.md`.
- Verify: `docker compose config -q` passes; `docker compose up` reaches `/health` 200.

### 9. Final gate
- `./gradlew build` with JaCoCo >= 95% (instruction, line, branch).
- Smoke: generate, redirect, custom code, rate limit, auth failure, `/metrics`.
- Diff public responses against Iteration 0 golden set.

## Risks

- Gson vs Jackson output differences (nulls, timestamps). Mitigate with golden tests.
- Flyway out of boot changes deploy order. Mitigate with compose `service_completed_successfully`.
- Coverage gate on moved code. Mitigate by testing per iteration.
