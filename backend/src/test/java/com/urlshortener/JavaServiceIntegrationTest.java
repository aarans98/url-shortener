package com.urlshortener;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.urlshortener.analytics.AnalyticsKafkaConfig;
import com.urlshortener.analytics.AnalyticsSettings;
import com.urlshortener.factory.MockServerFactory;
import com.urlshortener.instrumentation.MetricsRegistryFactory;
import com.urlshortener.model.UrlRecord;
import com.urlshortener.repository.UrlRepository;
import com.urlshortener.repository.cache.CacheKey;
import com.urlshortener.repository.cache.CacheStore;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JavaServiceIntegrationTest {

    private static final String USERNAME = "admin";
    private static final String PASSWORD = "secret";
    private static final String AUTH = "Basic " + Base64.getEncoder()
            .encodeToString((USERNAME + ":" + PASSWORD).getBytes(StandardCharsets.UTF_8));

    private static final UrlRepository PERSISTENCE = mock(UrlRepository.class);
    private static final CacheStore CACHE = mock(CacheStore.class);
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private static Server server;
    private static int port;

    @BeforeAll
    static void startServer() {
        port = freePort();
        AppConfig config = new AppConfig(
                port,
                "jdbc:h2:mem:unused",
                "sa",
                "",
                1,
                "localhost",
                6379,
                "",
                200,
                USERNAME,
                PASSWORD,
                "http://localhost:" + port,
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
        server = MockServerFactory.create(config, PERSISTENCE, CACHE, MetricsRegistryFactory.create());
        server.start();
    }

    @AfterAll
    static void stopServer() {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void resetMocks() {
        reset(PERSISTENCE, CACHE);
    }

    @Test
    void generatesStoresRedirectsAndReportsHealthThroughTheWiredServer() throws Exception {
        String destination = "https://example.com/real/service?q=1";
        when(PERSISTENCE.ping()).thenReturn(true);
        when(CACHE.ping()).thenReturn(true);

        HttpResponse<String> generated = post("/v1/generate", "{\"url\":\"" + destination + "\"}", AUTH);

        assertThat(generated.statusCode()).isEqualTo(200);
        String shortUrl = JsonParser.parseString(generated.body()).getAsJsonObject()
                .getAsJsonObject("data").get("short_url").getAsString();
        assertThat(shortUrl).startsWith("http://localhost:" + port + "/");
        String code = shortUrl.substring(shortUrl.lastIndexOf('/') + 1);

        ArgumentCaptor<String> storedCode = ArgumentCaptor.forClass(String.class);
        verify(PERSISTENCE).insert(storedCode.capture(), eq(destination), any(Instant.class), any(Instant.class));
        assertThat(storedCode.getValue()).isEqualTo(code);
        verify(CACHE).put(eq(CacheKey.forShortCode(code)), eq(destination), any(Duration.class));

        when(CACHE.get(CacheKey.forShortCode(code))).thenReturn(Optional.of(destination));
        HttpResponse<String> redirect = get("/" + code);
        assertThat(redirect.statusCode()).isEqualTo(302);
        assertThat(redirect.headers().firstValue("Location")).contains(destination);
        assertThat(redirect.headers().firstValue("Cache-Control")).contains("no-store");

        HttpResponse<String> health = get("/health");
        assertThat(health.statusCode()).isEqualTo(200);
        JsonObject healthBody = JsonParser.parseString(health.body()).getAsJsonObject();
        assertThat(healthBody.get("status").getAsString()).isEqualTo("UP");
        assertThat(healthBody.get("database").getAsString()).isEqualTo("UP");
        assertThat(healthBody.get("cache").getAsString()).isEqualTo("UP");

        HttpResponse<String> metrics = get("/metrics");
        assertThat(metrics.statusCode()).isEqualTo(200);
        assertThat(metrics.body())
                .contains("http_server_requests_total")
                .contains("http_server_request_duration_seconds_bucket")
                .contains("jvm_memory_used_bytes");
    }

    @Test
    void redirectsFromDatabaseAndRepopulatesCacheWhenCacheMisses() throws Exception {
        String destination = "https://example.com/from/database";
        Instant now = Instant.now();
        when(CACHE.get(CacheKey.forShortCode("Db0001"))).thenReturn(Optional.empty());
        when(PERSISTENCE.findActiveByShortCode("Db0001")).thenReturn(Optional.of(
                new UrlRecord(1L, "Db0001", destination, now, now.plus(Duration.ofDays(1)))));

        HttpResponse<String> redirect = get("/Db0001");

        assertThat(redirect.statusCode()).isEqualTo(302);
        assertThat(redirect.headers().firstValue("Location")).contains(destination);
        verify(CACHE).put(eq(CacheKey.forShortCode("Db0001")), eq(destination), any(Duration.class));
    }

    @Test
    void returnsNotFoundWhenRepositoryHasNoActiveRow() throws Exception {
        when(CACHE.get(anyString())).thenReturn(Optional.empty());
        when(PERSISTENCE.findActiveByShortCode(anyString())).thenReturn(Optional.empty());

        HttpResponse<String> response = get("/Old001");

        assertThat(response.statusCode()).isEqualTo(404);
    }

    @Test
    void healthReportsDegradedWhenOnlyCacheIsDown() throws Exception {
        when(PERSISTENCE.ping()).thenReturn(true);
        when(CACHE.ping()).thenReturn(false);

        HttpResponse<String> response = get("/health");

        assertThat(response.statusCode()).isEqualTo(200);
        JsonObject body = JsonParser.parseString(response.body()).getAsJsonObject();
        assertThat(body.get("status").getAsString()).isEqualTo("DEGRADED");
        assertThat(body.get("cache").getAsString()).isEqualTo("DOWN");
    }

    @Test
    void healthReportsDownWhenDatabaseIsDown() throws Exception {
        when(PERSISTENCE.ping()).thenReturn(false);
        when(CACHE.ping()).thenReturn(true);

        HttpResponse<String> response = get("/health");

        assertThat(response.statusCode()).isEqualTo(503);
        assertThat(JsonParser.parseString(response.body()).getAsJsonObject().get("status").getAsString())
                .isEqualTo("DOWN");
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to allocate a free port", exception);
        }
    }

    private static HttpResponse<String> post(String path, String body, String authorization) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (authorization != null) {
            builder.header("Authorization", authorization);
        }
        return HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build();
        return HTTP.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
