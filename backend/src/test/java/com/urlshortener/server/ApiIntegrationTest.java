package com.urlshortener.server;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.urlshortener.Server;
import com.urlshortener.AppConfig;
import com.urlshortener.analytics.AnalyticsKafkaConfig;
import com.urlshortener.analytics.AnalyticsPublisher;
import com.urlshortener.analytics.AnalyticsReadApi;
import com.urlshortener.analytics.AnalyticsSettings;
import com.urlshortener.analytics.NoOpAnalyticsPublisher;
import com.urlshortener.controller.AnalyticsController;
import com.urlshortener.controller.HealthController;
import com.urlshortener.controller.UrlController;
import com.urlshortener.interceptors.AuthFilter;
import com.urlshortener.interceptors.RateLimitFilter;
import com.urlshortener.instrumentation.InstrumentationService;
import com.urlshortener.instrumentation.MetricsRegistryFactory;
import com.urlshortener.repository.UrlRepository;
import com.urlshortener.repository.cache.CacheStore;
import com.urlshortener.service.AnalyticsService;
import com.urlshortener.service.Base62ShortCodeGenerator;
import com.urlshortener.service.ExpiredUrlCleanupJob;
import com.urlshortener.service.UrlService;
import com.urlshortener.validators.UrlValidator;
import com.zaxxer.hikari.HikariDataSource;
import io.micrometer.core.instrument.Counter;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import org.jdbi.v3.core.Jdbi;
import org.jdbi.v3.sqlobject.SqlObjectPlugin;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ApiIntegrationTest {

    private static final int PORT = 18_080;
    private static final String USERNAME = "admin";
    private static final String PASSWORD = "secret";
    private static final String AUTH = "Basic " + Base64.getEncoder()
            .encodeToString((USERNAME + ":" + PASSWORD).getBytes(StandardCharsets.UTF_8));

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private HikariDataSource dataSource;
    private Jdbi jdbi;
    private UrlRepository persistence;
    private Server server;
    private MetricsRegistryFactory.MetricsRuntime metricsRuntime;
    private PrometheusMeterRegistry registry;

    @BeforeAll
    void startServer() {
        AppConfig config = new AppConfig(
                PORT,
                "jdbc:h2:mem:api;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
                "sa",
                "",
                2,
                "localhost",
                6379,
                "",
                200,
                USERNAME,
                PASSWORD,
                "http://localhost:" + PORT,
                30,
                "http://localhost:3000",
                false,
                60,
                1_000,
                6,
                5,
                false,
                30,
                60,
                8_192,
                AnalyticsKafkaConfig.fromMap(Map.of()),
                AnalyticsSettings.fromMap(Map.of())
        );

        dataSource = new HikariDataSource();
        dataSource.setJdbcUrl(config.databaseUrl());
        dataSource.setUsername(config.databaseUser());
        dataSource.setPassword(config.databasePassword());
        dataSource.setMaximumPoolSize(2);
        dataSource.setPoolName("api-integration-test");

        metricsRuntime = MetricsRegistryFactory.create();
        registry = metricsRuntime.registry();
        InstrumentationService instrumentation = new InstrumentationService(registry);

        jdbi = Jdbi.create(dataSource).installPlugin(new SqlObjectPlugin());
        createTable();

        persistence = new UrlRepository(jdbi, instrumentation);
        CacheStore cache = new InMemoryCache(instrumentation);
        UrlService urlService = new UrlService(
                persistence,
                cache,
                new Base62ShortCodeGenerator(6),
                new UrlValidator(),
                config,
                Clock.systemUTC()
        );

        AnalyticsPublisher analytics = new NoOpAnalyticsPublisher();
        server = new Server(
                config,
                new UrlController(urlService, config, analytics),
                new HealthController(persistence, cache),
                new AuthFilter(config, instrumentation),
                new RateLimitFilter(config, instrumentation),
                cache,
                dataSource,
                new ExpiredUrlCleanupJob(persistence, config, instrumentation),
                instrumentation,
                metricsRuntime,
                analytics,
                new AnalyticsReadApi(
                        new AnalyticsController(mock(AnalyticsService.class)),
                        new AuthFilter(config, instrumentation),
                        mock(HikariDataSource.class))
        );
        server.start();
    }

    @AfterAll
    void stopServer() {
        if (server != null) {
            server.close();
            server.close();
        }
    }

    private void createTable() {
        jdbi.useHandle(handle -> {
            handle.execute("DROP TABLE IF EXISTS url_generation_idempotency");
            handle.execute("DROP TABLE IF EXISTS url_generation_idempotency");
            handle.execute("DROP TABLE IF EXISTS urls");
            handle.execute("""
                    CREATE TABLE urls (
                        id BIGSERIAL PRIMARY KEY,
                        short_code VARCHAR(64) NOT NULL UNIQUE,
                        actual_url VARCHAR(1024) NOT NULL,
                        created_at TIMESTAMP WITH TIME ZONE NOT NULL,
                        expires_at TIMESTAMP WITH TIME ZONE NOT NULL
                    )
                    """);
            handle.execute("""
                    CREATE TABLE url_generation_idempotency (
                        principal VARCHAR(128) NOT NULL,
                        idempotency_key VARCHAR(128) NOT NULL,
                        request_hash VARCHAR(64) NOT NULL,
                        short_code VARCHAR(64) NOT NULL,
                        created_at TIMESTAMP WITH TIME ZONE NOT NULL,
                        CONSTRAINT pk_url_generation_idempotency PRIMARY KEY (principal, idempotency_key)
                    )
                    """);
        });
    }

    @Test
    void rejectsGenerateWithoutBasicAuth() throws Exception {
        HttpResponse<String> response = post("/v1/generate", "{\"url\":\"https://example.com\"}", null);

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(errorCode(response)).isEqualTo("900401");
    }

    @Test
    void acceptsALowercaseBasicSchemeAndAddsCorsHeaders() throws Exception {
        String lowercaseAuth = "basic " + Base64.getEncoder()
                .encodeToString((USERNAME + ":" + PASSWORD).getBytes(StandardCharsets.UTF_8));

        HttpResponse<String> response = post("/v1/generate", "{\"url\":\"https://example.com\"}", lowercaseAuth);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin"))
                .contains("http://localhost:3000");
    }

    @Test
    void rejectsWrongCredentialsAndUnsupportedSchemes() throws Exception {
        String wrongPassword = "Basic " + Base64.getEncoder()
                .encodeToString((USERNAME + ":wrong").getBytes(StandardCharsets.UTF_8));

        HttpResponse<String> wrong = post("/v1/generate", "{\"url\":\"https://example.com\"}", wrongPassword);
        assertThat(wrong.statusCode()).isEqualTo(401);
        assertThat(errorCode(wrong)).isEqualTo("900401");
        assertThat(wrong.headers().firstValue("WWW-Authenticate")).isPresent();

        HttpResponse<String> bearer = post("/v1/generate", "{\"url\":\"https://example.com\"}", "Bearer token");
        assertThat(bearer.statusCode()).isEqualTo(401);
        assertThat(errorCode(bearer)).isEqualTo("900401");
    }

    @Test
    void generatesAndRedirectsAShortUrl() throws Exception {
        HttpResponse<String> generated = post(
                "/v1/generate",
                "{\"url\":\"https://example.com/a/long/path?q=1\"}",
                AUTH
        );

        assertThat(generated.statusCode()).isEqualTo(200);
        JsonObject body = json(generated.body());
        assertThat(body.get("success").getAsBoolean()).isTrue();
        String shortUrl = body.getAsJsonObject("data").get("short_url").getAsString();
        assertThat(shortUrl).startsWith("http://localhost:" + PORT + "/");

        String code = shortUrl.substring(shortUrl.lastIndexOf('/') + 1);
        HttpResponse<String> redirected = get("/" + code);
        assertThat(redirected.statusCode()).isEqualTo(302);
        assertThat(redirected.headers().firstValue("Location"))
                .contains("https://example.com/a/long/path?q=1");

        HttpResponse<String> canonical = get("/v1/short-url/" + code);
        assertThat(canonical.statusCode()).isEqualTo(302);
    }

    @Test
    void returnsTheDocumentedValidationErrors() throws Exception {
        HttpResponse<String> invalid = post(
                "/v1/generate",
                "{\"url\":\"ftp://example.com/file\"}",
                AUTH
        );
        assertThat(invalid.statusCode()).isEqualTo(400);
        assertThat(errorCode(invalid)).isEqualTo("900400");

        HttpResponse<String> missing = post("/v1/generate", "{}", AUTH);
        assertThat(missing.statusCode()).isEqualTo(400);
        assertThat(errorCode(missing)).isEqualTo("901400");
    }

    @Test
    void handlesEmptyMalformedNullAndBlankBodies() throws Exception {
        HttpResponse<String> empty = post("/v1/generate", "", AUTH);
        assertThat(empty.statusCode()).isEqualTo(400);
        assertThat(errorCode(empty)).isEqualTo("901400");

        HttpResponse<String> malformed = post("/v1/generate", "{not json", AUTH);
        assertThat(malformed.statusCode()).isEqualTo(400);
        assertThat(errorCode(malformed)).isEqualTo("900400");

        HttpResponse<String> nullBody = post("/v1/generate", "null", AUTH);
        assertThat(nullBody.statusCode()).isEqualTo(400);
        assertThat(errorCode(nullBody)).isEqualTo("901400");

        HttpResponse<String> nullUrl = post("/v1/generate", "{\"url\":null}", AUTH);
        assertThat(nullUrl.statusCode()).isEqualTo(400);
        assertThat(errorCode(nullUrl)).isEqualTo("901400");

        HttpResponse<String> blankUrl = post("/v1/generate", "{\"url\":\"  \"}", AUTH);
        assertThat(blankUrl.statusCode()).isEqualTo(400);
        assertThat(errorCode(blankUrl)).isEqualTo("901400");
    }

    @Test
    void returnsTheRouteNotFoundEnvelopeForUnmatchedPaths() throws Exception {
        HttpResponse<String> response = get("/no/such/route");

        assertThat(response.statusCode()).isEqualTo(404);
        JsonObject error = json(response.body()).getAsJsonArray("errors").get(0).getAsJsonObject();
        assertThat(error.get("code").getAsString()).isEqualTo("900404");
        assertThat(error.get("entity").getAsString()).isEqualTo("route");
    }

    @Test
    void returnsA500EnvelopeForUnexpectedInfrastructureFailures() throws Exception {
        jdbi.useHandle(handle -> handle.execute("DROP TABLE urls"));
        try {
            HttpResponse<String> response = post(
                    "/v1/generate",
                    "{\"url\":\"https://example.com\"}",
                    AUTH
            );

            assertThat(response.statusCode()).isEqualTo(500);
            assertThat(errorCode(response)).isEqualTo("900500");
        } finally {
            createTable();
        }
    }

    @Test
    void returnsNotFoundForUnknownAndExpiredCodes() throws Exception {
        assertThat(get("/zzzzzz").statusCode()).isEqualTo(404);

        Instant now = Instant.now();
        persistence.insert(
                "Ex12Pq",
                "https://example.com/expired",
                now.minus(Duration.ofDays(2)),
                now.minus(Duration.ofDays(1))
        );
        assertThat(get("/Ex12Pq").statusCode()).isEqualTo(404);
    }

    @Test
    void answersCorsPreflightWithoutAuthentication() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + PORT + "/v1/generate"))
                .timeout(Duration.ofSeconds(10))
                .header("Origin", "http://localhost:3000")
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "authorization,content-type")
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .build();

        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(204);
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin"))
                .contains("http://localhost:3000");
        assertThat(response.headers().firstValue("Access-Control-Allow-Headers"))
                .contains("Authorization, Content-Type");
    }

    @Test
    void healthReportsDatabaseAndCache() throws Exception {
        HttpResponse<String> response = get("/health");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("X-Request-Id")).isPresent();
        JsonObject body = json(response.body());
        assertThat(body.get("status").getAsString()).isEqualTo("UP");
    }

    @Test
    void echoesProvidedRequestIdHeader() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + PORT + "/health"))
                .timeout(Duration.ofSeconds(10))
                .header("X-Request-Id", "test-req-123")
                .GET()
                .build();

        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("X-Request-Id")).contains("test-req-123");
    }

    @Test
    void metricsEndpointExposesPrometheusTextExposition() throws Exception {
        get("/health");

        HttpResponse<String> response = get("/metrics");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Type"))
                .hasValueSatisfying(type -> assertThat(type).startsWith("text/plain"));
        assertThat(response.body())
                .contains("http_server_requests_total")
                .contains("http_server_request_duration_seconds_bucket")
                .contains("jvm_memory_used_bytes")
                .contains("application=\"url-shortener-api\"");
    }

    @Test
    void recordsSuccessfulRequestsAndLatencyHistograms() throws Exception {
        get("/health");

        assertThat(counter(
                "http.server.requests",
                "method", "GET",
                "route", "/health",
                "status", "200",
                "outcome", "success"
        ).count()).isGreaterThanOrEqualTo(1.0);
        assertThat(registry.get("http.server.request.duration")
                .tags("route", "/health", "outcome", "success")
                .timer())
                .isNotNull();
        assertThat(registry.scrape()).contains("http_server_request_duration_seconds_bucket");
    }

    @Test
    void recordsFailureDetailsForAuthValidationAndNotFoundPaths() throws Exception {
        post("/v1/generate", "{\"url\":\"https://example.com\"}", null);
        post("/v1/generate", "{\"url\":\"ftp://example.com/file\"}", AUTH);
        post("/v1/generate", "{}", AUTH);
        get("/v1/does-not-exist");
        get("/Zz9Zz9");

        assertThat(counter(
                "http.server.failures",
                "method", "POST",
                "route", "/v1/generate",
                "status", "401",
                "error_code", "900401",
                "entity", "auth",
                "reason", "Unauthorized"
        ).count()).isGreaterThanOrEqualTo(1.0);
        assertThat(counter(
                "http.server.failures",
                "method", "POST",
                "route", "/v1/generate",
                "status", "400",
                "error_code", "900400",
                "entity", "url",
                "reason", "Invalid url format"
        ).count()).isGreaterThanOrEqualTo(1.0);
        assertThat(counter(
                "http.server.failures",
                "method", "POST",
                "route", "/v1/generate",
                "status", "400",
                "error_code", "901400",
                "entity", "url",
                "reason", "Missing mandatory field"
        ).count()).isGreaterThanOrEqualTo(1.0);
        assertThat(counter(
                "http.server.failures",
                "method", "GET",
                "route", "unmatched",
                "status", "404",
                "error_code", "900404",
                "entity", "route",
                "reason", "Route not found"
        ).count()).isGreaterThanOrEqualTo(1.0);
        assertThat(counter(
                "http.server.failures",
                "method", "GET",
                "route", "/:id",
                "status", "404",
                "error_code", "900404",
                "entity", "url",
                "reason", "Short url not found or expired"
        ).count()).isGreaterThanOrEqualTo(1.0);
    }

    @Test
    void recordsRedirectsAsSuccessfulRequestsAndTracksCacheOutcomes() throws Exception {
        HttpResponse<String> generated = post(
                "/v1/generate",
                "{\"url\":\"https://example.com/metrics\"}",
                AUTH
        );
        String shortUrl = json(generated.body())
                .getAsJsonObject("data").get("short_url").getAsString();
        String code = shortUrl.substring(shortUrl.lastIndexOf('/') + 1);

        assertThat(get("/" + code).statusCode()).isEqualTo(302);
        assertThat(get("/" + code).statusCode()).isEqualTo(302);
        assertThat(get("/Yy8Yy8").statusCode()).isEqualTo(404);

        assertThat(counter(
                "http.server.requests",
                "method", "GET",
                "route", "/:id",
                "status", "302",
                "outcome", "success"
        ).count()).isGreaterThanOrEqualTo(1.0);
        assertThat(counter(
                "urlshortener.cache.requests",
                "operation", "get",
                "result", "hit"
        ).count()).isGreaterThanOrEqualTo(1.0);
        assertThat(counter(
                "urlshortener.cache.requests",
                "operation", "get",
                "result", "miss"
        ).count()).isGreaterThanOrEqualTo(1.0);
    }

    private Counter counter(String name, String... tags) {
        Counter counter = registry.get(name).tags(tags).counter();
        assertThat(counter).as("counter %s with tags %s", name, tags).isNotNull();
        return counter;
    }

    private HttpResponse<String> post(String path, String body, String authorization) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + PORT + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (authorization != null) {
            builder.header("Authorization", authorization);
        }
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + PORT + path))
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private String errorCode(HttpResponse<String> response) {
        return json(response.body()).getAsJsonArray("errors").get(0).getAsJsonObject().get("code").getAsString();
    }

    private static JsonObject json(String body) {
        return JsonParser.parseString(body).getAsJsonObject();
    }

    private static final class InMemoryCache implements CacheStore {

        private final Map<String, String> values = new ConcurrentHashMap<>();
        private final InstrumentationService instrumentation;

        InMemoryCache(InstrumentationService instrumentation) {
            this.instrumentation = instrumentation;
        }

        @Override
        public Optional<String> get(String key) {
            long start = System.nanoTime();
            Optional<String> value = Optional.ofNullable(values.get(key));
            instrumentation.cacheLookup(
                    "get",
                    value.isPresent(),
                    Duration.ofNanos(Math.max(0, System.nanoTime() - start))
            );
            return value;
        }

        @Override
        public void put(String key, String value, Duration ttl) {
            values.put(key, value);
        }

        @Override
        public void delete(String key) {
            values.remove(key);
        }

        @Override
        public boolean ping() {
            return true;
        }

        @Override
        public void close() {
            values.clear();
        }
    }
}
