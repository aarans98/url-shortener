# URL Shortener API

Java 21 + Gradle + Lombok + Spark microservice. No Spring, no DI framework.
All objects are wired by hand in `factory/ServerFactory`. Public routes, status
codes, and the JSON envelope must not change.

## Build and test

Use JDK 21. Gradle wrapper pins Gradle 8.14.3.

```bash
./gradlew build                      # compile, test, JaCoCo 95% gate
./gradlew test                       # unit and integration tests, all mocked
./gradlew test --tests '*MigrationTest*'
./gradlew installDist                # bin/url-shortener-api + lib/ (used by Docker)
./gradlew jacocoTestCoverageVerification
```

Tests do not start containers. Persistence and cache are mocked
(`factory/MockServerFactory` in test sources for the HTTP stack, Mockito for Flyway).
Exception: `analytics-workers` tests run on a real TimescaleDB container (Testcontainers),
because upsert, hypertable chunks, and retention need a real Postgres.

## Layout

- `Main` -> `factory/ServerFactory.create(config)` -> `Server` (routes, filters, lifecycle)
- `controller/` Spark handlers only; `service/` business logic; `repository/` Jdbi
  SQL interfaces, row mappers, Redis cache; `interceptors/` filters;
  `instrumentation/` metrics; `contracts/` JSON DTOs; `exception/` error handling;
  `db/migration/flyway/Migration` is a separate entry point, not run at server boot.
- Flyway SQL: `src/main/resources/db/migration/V<n>__<desc>.sql`. Never edit an applied migration.

## Environment

Required (startup fails fast): `DB_PASSWORD`, `BASIC_AUTH_USERNAME`, `BASIC_AUTH_PASSWORD`,
`ANALYTICS_DB_URL` (must start with `jdbc:postgresql`), `ANALYTICS_ADMIN_USERNAME`, `ANALYTICS_ADMIN_PASSWORD`.
`ANALYTICS_ADMIN_*` are the only credentials that open `/v1/analytics/*`. `BASIC_AUTH_*` does not grant analytics access.

Optional, with defaults from `AppConfig.fromMap`: `PORT` (8080), `DB_URL`, `DB_USER`,
`DB_POOL_SIZE` (10), `REDIS_HOST` (localhost), `REDIS_PORT` (6379), `REDIS_PASSWORD`,
`REDIS_TIMEOUT_MS` (250), `PUBLIC_BASE_URL`, `CORS_ALLOWED_ORIGIN`, `URL_TTL_DAYS` (30),
`CLEANUP_ENABLED`, `CLEANUP_INTERVAL_MINUTES` (60), `CLEANUP_BATCH_SIZE` (1000),
`SHORT_CODE_LENGTH` (6), `SHORT_CODE_MAX_ATTEMPTS` (5), `RATE_LIMIT_ENABLED`,
`RATE_LIMIT_GENERATE_REQUESTS` (30), `RATE_LIMIT_WINDOW_SECONDS` (60), `MAX_REQUEST_BODY_BYTES` (8192).

Secrets come from env only. Never hardcode them.

## Docker

```bash
docker build -t url-shortener-api:local ./backend
docker run --rm --entrypoint java url-shortener-api:local -cp "lib/*" com.urlshortener.db.migration.flyway.Migration   # run migrations
docker compose config >/dev/null     # validate compose file (docker-compose v2 binary)
docker compose up --build            # postgres, redis, migrate (one-shot), api, web, monitoring
```

- The image runs as non-root `app`, on `eclipse-temurin:21-jre`, built with `installDist`.
- The `migrate` compose service overrides `entrypoint` to run Flyway; `api` starts only after it completes successfully.
- OpenTelemetry Java agent is baked into the image (`JAVA_TOOL_OPTIONS`); the migrate service clears it.

## Agent Rules (Strict)

1. **Zero guessing.** Do not invent new patterns, libraries, or conventions. Only use what is defined in the skills under `.claude/skills/` or already present in this repo. If no precedent exists, stop and ask.
2. **No architectural refactoring and no renaming** of classes, methods, or variables unless explicitly requested.
3. **Ask when uncertain.** If required context is missing or ambiguous, ask before writing code. State what is unclear and the options considered.
4. **Every change is tested and verified.** Add or update tests for each change, run `./gradlew test` (and the affected test class), and report the actual result. Do not claim success without running the tests.
5. **Lean, modular functions.** Keep functions short and direct. If logic has a long list of steps or branches, split it into several well-named private functions.
