package com.urlshortener.controller;

import com.urlshortener.AppConfig;
import com.urlshortener.exception.ApiException;
import com.urlshortener.repository.UrlRepository;
import com.urlshortener.repository.cache.CacheStore;
import com.urlshortener.service.UrlService;
import com.urlshortener.validators.UrlValidator;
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
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UrlControllerTest {

    private final AppConfig config = AppConfig.fromMap(Map.of(
            "DB_PASSWORD", "test-db-password",
            "BASIC_AUTH_USERNAME", "admin",
            "BASIC_AUTH_PASSWORD", "secret"));
    private final AtomicInteger codes = new AtomicInteger();
    private Jdbi jdbi;
    private UrlController controller;

    @BeforeEach
    void setUp() {
        jdbi = Jdbi.create(
                "jdbc:h2:mem:url-controller;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
                "sa",
                ""
        ).installPlugin(new SqlObjectPlugin());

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

        UrlService service = new UrlService(
                new UrlRepository(jdbi),
                new NoopCache(),
                () -> String.format("K%05d", codes.incrementAndGet()),
                new UrlValidator(),
                config,
                Clock.systemUTC()
        );
        controller = new UrlController(service, config);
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

    private static String basic(String username, String password) {
        return encoded(username + ":" + password);
    }

    private static String encoded(String credentials) {
        return "Basic " + Base64.getEncoder()
                .encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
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
    }

    private static final class StubResponse extends Response {

        @Override
        public void type(String contentType) {
        }
    }
}
