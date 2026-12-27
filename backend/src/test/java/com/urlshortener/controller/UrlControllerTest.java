package com.urlshortener.controller;

import com.urlshortener.AppConfig;
import com.urlshortener.analytics.AnalyticsPublisher;
import com.urlshortener.analytics.KafkaAnalyticsPublisher;
import com.urlshortener.analytics.NoOpAnalyticsPublisher;
import com.urlshortener.events.util.VisitorHasher;
import com.urlshortener.exception.ApiException;
import com.urlshortener.instrumentation.InstrumentationService;
import com.urlshortener.repository.UrlRepository;
import com.urlshortener.repository.cache.CacheStore;
import com.urlshortener.service.UrlService;
import com.urlshortener.validators.UrlValidator;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.apache.kafka.clients.producer.Producer;
import org.jdbi.v3.core.Jdbi;
import org.jdbi.v3.sqlobject.SqlObjectPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import spark.Request;
import spark.Response;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UrlControllerTest {

    private final AppConfig config = AppConfig.fromMap(Map.of(
            "DB_PASSWORD", "test-db-password",
            "BASIC_AUTH_USERNAME", "admin",
            "BASIC_AUTH_PASSWORD", "secret"));
    private Jdbi jdbi;
    private UrlController controller;

    @BeforeEach
    void setUp() {
        jdbi = Jdbi.create(
                "jdbc:h2:mem:url-controller;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
                "sa",
                ""
        ).installPlugin(new SqlObjectPlugin());

        createTables();
        controller = controllerWith(new NoOpAnalyticsPublisher());
    }

    @Test
    void rejectsNullAndBlankBodiesBeforeCallingTheService() {
        assertThatThrownBy(() -> controller.generate(new StubRequest(null), new StubResponse()))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status()).isEqualTo(400);
                    assertThat(exception.code()).isEqualTo("901400");
                });

        assertThatThrownBy(() -> controller.generate(new StubRequest("   "), new StubResponse()))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.code()).isEqualTo("901400"));
    }

    @Test
    void rejectsBodiesLargerThanTheConfiguredLimit() {
        StubRequest request = new StubRequest("{\"url\":\"" + "x".repeat(9_000) + "\"}");

        assertThatThrownBy(() -> controller.generate(request, new StubResponse()))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status()).isEqualTo(413);
                    assertThat(exception.code()).isEqualTo("900413");
                });
    }

    @Test
    void trimsIdempotencyKeysAndPersistsTheBasicAuthPrincipal() {
        StubRequest request = jsonRequest("{\"url\":\"https://example.com/one\"}");
        request.headers.put("Idempotency-Key", "  idem-1  ");
        request.headers.put("Authorization", basic("admin", "secret"));

        String first = (String) controller.generate(request, new StubResponse());

        StubRequest replay = jsonRequest("{\"url\":\"https://example.com/one\"}");
        replay.headers.put("Idempotency-Key", "idem-1");
        replay.headers.put("Authorization", basic("admin", "secret"));
        String second = (String) controller.generate(replay, new StubResponse());

        assertThat(first).contains("short_url");
        assertThat(second).isEqualTo(first);
        assertThat(principalFor("idem-1")).isEqualTo("admin");
        assertThat(rowCount()).isEqualTo(1);
    }

    @Test
    void rejectsBlankOversizedAndControlCharacterIdempotencyKeys() {
        assertInvalidIdempotencyKey("   ");
        assertInvalidIdempotencyKey("x".repeat(129));
        assertInvalidIdempotencyKey("bad\u0001key");
        assertInvalidIdempotencyKey("bad\u007fkey");
    }

    @Test
    void fallsBackToAnonymousForMissingMalformedColonlessAndBlankAuthorization() {
        generateWithAuthorization(null, "missing");
        generateWithAuthorization("Bearer token", "not-basic");
        generateWithAuthorization("Basic !!!not-base64!!!", "malformed");
        generateWithAuthorization(encoded("admin"), "colonless");
        generateWithAuthorization(encoded(":secret"), "blank-user");
        generateWithAuthorization(basic("admin", "secret"), "named");

        assertThat(principalFor("missing")).isEqualTo("anonymous");
        assertThat(principalFor("not-basic")).isEqualTo("anonymous");
        assertThat(principalFor("malformed")).isEqualTo("anonymous");
        assertThat(principalFor("colonless")).isEqualTo("admin");
        assertThat(principalFor("blank-user")).isEqualTo("anonymous");
        assertThat(principalFor("named")).isEqualTo("admin");
    }

    @SuppressWarnings("unchecked")
    @Test
    void redirectAndCreateResponsesMatchWithAnalyticsOnAndOff() {
        List<Exchange> withoutAnalytics = runScenario(new NoOpAnalyticsPublisher());

        Producer<String, String> producer = mock(Producer.class);
        when(producer.send(any())).thenReturn(CompletableFuture.completedFuture(null));
        KafkaAnalyticsPublisher analytics = new KafkaAnalyticsPublisher(
                producer,
                "url-events",
                100,
                Clock.systemUTC(),
                new VisitorHasher("parity-secret".getBytes(StandardCharsets.UTF_8)),
                new InstrumentationService(new SimpleMeterRegistry()));
        List<Exchange> withAnalytics;
        try {
            withAnalytics = runScenario(analytics);
            verify(producer, timeout(2_000).times(3)).send(any());
        } finally {
            analytics.close();
        }

        assertThat(withoutAnalytics.get(1).status()).isEqualTo(302);
        assertThat(withoutAnalytics.get(2).status()).isEqualTo(404);
        assertThat(withAnalytics).isEqualTo(withoutAnalytics);
    }

    private List<Exchange> runScenario(AnalyticsPublisher analytics) {
        createTables();
        UrlController target = controllerWith(analytics);
        StubRequest create = jsonRequest("{\"url\":\"https://example.com/one\"}");
        create.headers.put("Authorization", basic("admin", "secret"));

        return List.of(
                exchange(response -> target.generate(create, response)),
                exchange(response -> target.redirect(redirectRequest("K00001"), response)),
                exchange(response -> target.redirect(redirectRequest("missing"), response)));
    }

    private static Exchange exchange(Function<StubResponse, Object> handler) {
        StubResponse response = new StubResponse();
        try {
            Object body = handler.apply(response);
            return new Exchange(response.statusCode, response.headers, body);
        } catch (ApiException exception) {
            return new Exchange(exception.status(), response.headers, exception.code());
        }
    }

    private void createTables() {
        jdbi.useHandle(handle -> {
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

    private UrlController controllerWith(AnalyticsPublisher analytics) {
        AtomicInteger codes = new AtomicInteger();
        UrlService service = new UrlService(
                new UrlRepository(jdbi),
                new NoopCache(),
                () -> String.format("K%05d", codes.incrementAndGet()),
                new UrlValidator(),
                config,
                Clock.systemUTC()
        );
        return new UrlController(service, config, analytics);
    }

    private void assertInvalidIdempotencyKey(String key) {
        StubRequest request = jsonRequest("{\"url\":\"https://example.com/one\"}");
        request.headers.put("Idempotency-Key", key);

        assertThatThrownBy(() -> controller.generate(request, new StubResponse()))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status()).isEqualTo(400);
                    assertThat(exception.code()).isEqualTo("902400");
                });
    }

    private void generateWithAuthorization(String authorization, String idempotencyKey) {
        StubRequest request = jsonRequest("{\"url\":\"https://example.com/" + idempotencyKey + "\"}");
        request.headers.put("Idempotency-Key", idempotencyKey);
        if (authorization != null) {
            request.headers.put("Authorization", authorization);
        }
        controller.generate(request, new StubResponse());
    }

    private String principalFor(String idempotencyKey) {
        return jdbi.withHandle(handle -> handle
                .createQuery("SELECT principal FROM url_generation_idempotency WHERE idempotency_key = :key")
                .bind("key", idempotencyKey)
                .mapTo(String.class)
                .one());
    }

    private int rowCount() {
        return jdbi.withHandle(handle -> handle
                .createQuery("SELECT COUNT(*) FROM url_generation_idempotency")
                .mapTo(Integer.class)
                .one());
    }

    private static StubRequest jsonRequest(String body) {
        return new StubRequest(body);
    }

    private static StubRequest redirectRequest(String shortCode) {
        StubRequest request = new StubRequest(null);
        request.params.put(":id", shortCode);
        request.headers.put("User-Agent", "parity-agent");
        return request;
    }

    private static String basic(String username, String password) {
        return encoded(username + ":" + password);
    }

    private static String encoded(String credentials) {
        return "Basic " + Base64.getEncoder()
                .encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
    }

    private record Exchange(int status, Map<String, String> headers, Object body) {
    }

    private static final class NoopCache implements CacheStore {

        @Override
        public Optional<String> get(String key) {
            return Optional.empty();
        }

        @Override
        public void put(String key, String value, Duration ttl) {
        }

        @Override
        public void delete(String key) {
        }

        @Override
        public boolean ping() {
            return true;
        }

        @Override
        public void close() {
        }
    }

    private static final class StubRequest extends Request {

        private final String body;
        private final Map<String, String> headers = new HashMap<>();
        private final Map<String, String> params = new HashMap<>();

        private StubRequest(String body) {
            this.body = body;
        }

        @Override
        public String body() {
            return body;
        }

        @Override
        public byte[] bodyAsBytes() {
            return body == null ? null : body.getBytes(StandardCharsets.UTF_8);
        }

        @Override
        public String headers(String header) {
            return headers.get(header);
        }

        @Override
        public String params(String param) {
            return params.get(param);
        }

        @Override
        public String ip() {
            return "203.0.113.7";
        }
    }

    private static final class StubResponse extends Response {

        private final Map<String, String> headers = new HashMap<>();
        private int statusCode = 200;

        @Override
        public void status(int statusCode) {
            this.statusCode = statusCode;
        }

        @Override
        public void type(String contentType) {
            headers.put("Content-Type", contentType);
        }

        @Override
        public void header(String header, String value) {
            headers.put(header, value);
        }
    }
}
