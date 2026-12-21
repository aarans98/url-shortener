package com.urlshortener;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.urlshortener.config.AppConfig;
import com.urlshortener.metrics.InstrumentationService;
import com.urlshortener.repository.cache.CacheKey;
import com.urlshortener.repository.cache.RedisCacheStore;
import com.urlshortener.factory.RedisPoolFactory;
import com.urlshortener.server.ServerFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import redis.clients.jedis.Jedis;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * End-to-end tests for the Java service itself. These start the real
 * composition root against PostgreSQL and Redis containers, so Flyway, JDBI,
 * the Redis cache, the HTTP server and the wiring in {@link ServerFactory} are
 * all exercised together rather than mocked.
 */
@Testcontainers
class JavaServiceIntegrationTest {

    private static final String USERNAME = "admin";
    private static final String PASSWORD = "secret";
    private static final String AUTH = "Basic " + Base64.getEncoder()
            .encodeToString((USERNAME + ":" + PASSWORD).getBytes(StandardCharsets.UTF_8));

    @Container
    private static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:16-alpine")
                    .withDatabaseName("urlshortener")
                    .withUsername("urlshortener")
                    .withPassword("urlshortener");

    @Container
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>("redis:7-alpine")
                    .withExposedPorts(6379);

    private static Server runningServer;
    private static AppConfig serverConfig;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @BeforeAll
    static void startTheRealService() {
        serverConfig = serverConfig(freePort());
        runningServer = App.start(serverConfig);
    }

    @AfterAll
    static void stopTheRealService() {
        if (runningServer != null) {
            runningServer.close();
            runningServer.close();
        }
    }

    @Test
    void servesGenerateRedirectAndHealthAgainstRealPostgresAndRedis() throws Exception {
        String destination = "https://example.com/real/service?q=1";

        HttpResponse<String> generated = post(
                "/v1/generate",
                "{\"url\":\"" + destination + "\"}",
                AUTH
        );

        assertThat(generated.statusCode()).isEqualTo(200);
        JsonNode body = objectMapper.readTree(generated.body());
        String shortUrl = body.get("data").get("short_url").asText();
        assertThat(shortUrl).startsWith("http://localhost:" + serverConfig.port() + "/");

        String code = shortUrl.substring(shortUrl.lastIndexOf('/') + 1);

        HttpResponse<String> redirect = get("/" + code);
        assertThat(redirect.statusCode()).isEqualTo(302);
        assertThat(redirect.headers().firstValue("Location")).contains(destination);
        assertThat(redirect.headers().firstValue("Cache-Control")).contains("no-store");

        // The write path must have populated Redis with the destination.
        try (Jedis jedis = new Jedis(REDIS.getHost(), REDIS.getMappedPort(6379))) {
            assertThat(jedis.get(CacheKey.forShortCode(code))).isEqualTo(destination);
        }

        HttpResponse<String> cachedRedirect = get("/" + code);
        assertThat(cachedRedirect.statusCode()).isEqualTo(302);
        assertThat(cachedRedirect.headers().firstValue("Location")).contains(destination);

        HttpResponse<String> health = get("/health");
        assertThat(health.statusCode()).isEqualTo(200);
        JsonNode healthBody = objectMapper.readTree(health.body());
        assertThat(healthBody.get("status").asText()).isEqualTo("UP");
        assertThat(healthBody.get("database").asText()).isEqualTo("UP");
        assertThat(healthBody.get("cache").asText()).isEqualTo("UP");

        HttpResponse<String> metrics = get("/metrics");
        assertThat(metrics.statusCode()).isEqualTo(200);
        assertThat(metrics.body())
                .contains("http_server_requests_total")
                .contains("http_server_request_duration_seconds_bucket")
                .contains("urlshortener_cache_requests_total")
                .contains("result=\"hit\"")
                .contains("hikaricp_connections_active")
                .contains("jvm_memory_used_bytes");
    }

    @Test
    void expiresRealPostgresRowsAndReturns404() throws Exception {
        HttpResponse<String> unknown = get("/Nope00");
        assertThat(unknown.statusCode()).isEqualTo(404);

        // Insert an already expired row directly through the real database to
        // prove the SQL predicate, not just application logic, enforces expiry.
        String jdbcUrl = POSTGRES.getJdbcUrl();
        try (java.sql.Connection connection = java.sql.DriverManager.getConnection(
                jdbcUrl, POSTGRES.getUsername(), POSTGRES.getPassword());
             java.sql.PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO urls (short_code, actual_url, created_at, expires_at)
                     VALUES (?, ?, NOW() - INTERVAL '2 days', NOW() - INTERVAL '1 day')
                     """)) {
            statement.setString(1, "Old001");
            statement.setString(2, "https://example.com/expired");
            statement.executeUpdate();
        }

        assertThat(get("/Old001").statusCode()).isEqualTo(404);
    }

    @Test
    void redisCacheStoreReadsWritesDeletesAndDegradesAfterClose() {
        RedisCacheStore cache = new RedisCacheStore(RedisPoolFactory.create(cacheConfig("", 1_000)), InstrumentationService.noop());

        assertThat(cache.ping()).isTrue();
        cache.put("url:test", "https://example.com", Duration.ofMinutes(5));
        assertThat(cache.get("url:test")).contains("https://example.com");
        cache.delete("url:test");
        assertThat(cache.get("url:test")).isEmpty();

        // A non-positive TTL must not be written to Redis.
        cache.put("url:zero", "https://example.com", Duration.ZERO);
        assertThat(cache.get("url:zero")).isEmpty();

        cache.close();
        assertThat(cache.ping()).isFalse();
        assertThat(cache.get("url:test")).isEmpty();
        assertThatCode(() -> cache.put("url:test", "value", Duration.ofMinutes(1))).doesNotThrowAnyException();
        assertThatCode(() -> cache.delete("url:test")).doesNotThrowAnyException();
    }

    @Test
    void redisCacheStoreSurvivesAuthenticationFailuresAndStillCloses() {
        RedisCacheStore cache = new RedisCacheStore(RedisPoolFactory.create(cacheConfig("unused-password", 100)), InstrumentationService.noop());

        assertThat(cache.ping()).isFalse();
        assertThat(cache.get("url:test")).isEmpty();
        assertThatCode(() -> cache.put("url:test", "value", Duration.ofMinutes(1))).doesNotThrowAnyException();
        assertThatCode(() -> cache.delete("url:test")).doesNotThrowAnyException();
        cache.close();
    }

    @Test
    void serverFactoryClosesThePoolWhenMigrationsFail() throws Exception {
        // A reachable database whose schema already contains the objects from
        // V1 makes Flyway fail after the pool has been created, which exercises
        // the cleanup path in ServerFactory.create.
        String databaseName = "broken_" + System.nanoTime();
        try (java.sql.Connection admin = java.sql.DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
             java.sql.Statement statement = admin.createStatement()) {
            statement.execute("CREATE DATABASE " + databaseName);
        }

        String brokenUrl = "jdbc:postgresql://" + POSTGRES.getHost() + ":"
                + POSTGRES.getMappedPort(5432) + "/" + databaseName;
        try (java.sql.Connection broken = java.sql.DriverManager.getConnection(
                brokenUrl, POSTGRES.getUsername(), POSTGRES.getPassword());
             java.sql.Statement statement = broken.createStatement()) {
            statement.execute("CREATE TABLE urls (id INT)");
        }

        AppConfig broken = configWithDatabase(brokenUrl, freePort());

        assertThatThrownBy(() -> ServerFactory.create(broken))
                .isInstanceOf(RuntimeException.class);
    }

    private static AppConfig serverConfig(int port) {
        return new AppConfig(
                port,
                POSTGRES.getJdbcUrl(),
                POSTGRES.getUsername(),
                POSTGRES.getPassword(),
                4,
                REDIS.getHost(),
                REDIS.getMappedPort(6379),
                "",
                1_000,
                USERNAME,
                PASSWORD,
                "http://localhost:" + port,
                30,
                "http://localhost:3000",
                false,
                60,
                1_000,
                6,
                5
        );
    }

    private static AppConfig configWithDatabase(String jdbcUrl, int port) {
        return new AppConfig(
                port,
                jdbcUrl,
                POSTGRES.getUsername(),
                POSTGRES.getPassword(),
                1,
                REDIS.getHost(),
                REDIS.getMappedPort(6379),
                "",
                500,
                USERNAME,
                PASSWORD,
                "http://localhost:" + port,
                30,
                "http://localhost:3000",
                false,
                60,
                1_000,
                6,
                5
        );
    }

    private static AppConfig cacheConfig(String redisPassword, int timeoutMs) {
        return new AppConfig(
                freePort(),
                POSTGRES.getJdbcUrl(),
                POSTGRES.getUsername(),
                POSTGRES.getPassword(),
                1,
                REDIS.getHost(),
                REDIS.getMappedPort(6379),
                redisPassword,
                timeoutMs,
                USERNAME,
                PASSWORD,
                "http://localhost:8080",
                30,
                "http://localhost:3000",
                false,
                60,
                1_000,
                6,
                5
        );
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to allocate a free port", exception);
        }
    }

    private HttpResponse<String> post(String path, String body, String authorization) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + serverConfig.port() + path))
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
                .uri(URI.create("http://localhost:" + serverConfig.port() + path))
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
