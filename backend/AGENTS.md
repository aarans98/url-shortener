# Backend AGENTS

## Structure & wiring
- Manual DI (no framework): `App.start(AppConfig)` -> `ServerFactory.create(...)` (Hikari, Flyway migrate, `Jdbi` + `SqlObjectPlugin`, Redis, repos/services/controllers/filter/cleanup) -> `new Server(...)` (`server/ServerFactory.java`, `Server.java`, `App.java`).
- Package roles: `api/dto` JSON records (`@JsonProperty` snake_case); `controller` Spark handlers only; `service` business logic; `repository` JDBI interface + row mapper + `UrlPersistence` gateway; `repository/cache` cache contract/Redis/key/instrumented decorator; `metrics` Micrometer registry, instrumentation, HTTP filter, route normalization; `model` records/exceptions; `validator`/`util` helpers.

## Adding/changing an endpoint
- Register routes in `Server.configureRoutes()` (keep registration order: exact routes such as `/health` and `/metrics` before `/:id` before `/*`). Add `before("/path", authFilter)` only for protected write routes; redirects stay public. See `Server.java`.
- Controller pattern: `(Request, Response) -> Object`, set `res.type("application/json")`, return `JsonUtils.write(dto)` or throw an `ErrorUtils`/`ApiException` (`controller/UrlController.java`). Controllers do not call `Spark.*` statics.
- Wire new dependencies in `ServerFactory.create(...)` and pass through `Server` constructor. `Server.close()` is idempotent and closes `cleanupJob -> cacheStore -> dataSource -> metricsRuntime`; keep close order safe.

## Conventions
- Config: immutable `AppConfig` record; `fromEnvironment()` -> `fromMap(Map)` with defaults/validation/fail-fast errors (`config/AppConfig.java`). New config = record component + validation + default + tests. Record constructor is positional (update all manual `new AppConfig(...)` call sites when fields change).
- Errors: throw `ApiException` via `ErrorUtils` factories; envelope is fixed `{success:false,errors:[{code,entity,cause}]}` and success `{success:true,data:{short_url}}` (`util/ErrorUtils.java`, `ErrorWriter.java`, `api/dto/*`). Filters use `halt(...)` (`filter/AuthFilter.java`). Non-`ApiException`s become generic 500 in `Server.configureErrorHandling()`.
- Persistence: SQL lives on `UrlRepository` interface (`@SqlQuery`/`@SqlUpdate`, `@RegisterRowMapper(UrlRowMapper.class)`); all access goes through `UrlPersistence` (`jdbi.onDemand(...)` per call, translate to `RepositoryException`; SQLState `23505` -> `ShortCodeCollisionException`; `ping()` returns false, never throws) (`repository/UrlRepository.java`, `UrlPersistence.java`). No ORM.
- Migrations: add new `V{n}__*.sql` under `src/main/resources/db/migration`; never edit applied migrations. Flyway runs at startup (`ServerFactory.migrate()`, `cleanDisabled(true)`). Production SQL is PostgreSQL-specific.
- Redis/cache: cache-aside key `url:{code}` (`repository/cache/CacheKey.java`). Cache failures must be swallowed (miss/false), never break redirects; health is `DEGRADED` (200) when DB up/cache down, `DOWN` (503) only when DB down (`RedisCacheStore.java`, `HealthController.java`). Cache hit/miss and lookup latency, plus swallowed Redis exceptions, are recorded inside `RedisCacheStore`.
- Metrics: all application code emits through `InstrumentationService`; keep tags bounded and never use raw paths, short codes, URLs, or exception messages. `HttpRoutes.normalize(...)` supplies the `route` label. Failure detail is recorded exactly once at `ApiException`/generic exception mappers, `Server.notFound`, and `AuthFilter.unauthorized` (because `halt()` bypasses exception mappers). `MetricsRegistryFactory` owns the `PrometheusMeterRegistry` and JVM binders; `/metrics` returns `registry.scrape()` with the Prometheus content type (`Server.java`, `server/ServerFactory.java`).

## Tests (JUnit 5 + AssertJ, no Mockito)
- Naming: `*Test` classes, descriptive sentence method names. Use fakes/lambdas/small stubs (e.g. `CacheStore` fake, `() -> "AAAAAA"` generator, `Clock.fixed(...)`) as in `service/UrlServiceTest.java`.
- H2 slice tests (no Docker): per-class in-memory DB with unique name (`jdbc:h2:mem:<name>;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE`), `DROP TABLE IF EXISTS urls` + hand-written simplified schema in `@BeforeEach` (H2 cannot run V1 Flyway SQL). Canonical: `repository/UrlRepositoryTest.java`.
- Controller tests stub Spark `Request`/`Response` (`controller/UrlControllerTest.java`); `ApiIntegrationTest` builds `Server` directly on fixed port 18080 with H2 + `InMemoryCache` + a real `PrometheusMeterRegistry` and uses JDK `HttpClient` (`server/ApiIntegrationTest.java`). Metric assertions read the registry or `/metrics`.
- Metrics unit tests: `metrics/InstrumentationServiceTest`, `metrics/HttpRoutesTest`, `metrics/MetricsRegistryFactoryTest`.
- `JavaServiceIntegrationTest` is the only Testcontainers test (real Postgres+Redis, `App.start()`, exercises Flyway/wiring). No-Docker subset: `./gradlew test` (won't meet coverage gate).
- Gotchas: adding columns/fields means updating hand-written H2 schemas across tests and any manual `new AppConfig(...)` / `new Server(...)` call sites. Keep the HTTP contract/routes/aliases and `302`+`Cache-Control: no-store` redirect behavior intact.
