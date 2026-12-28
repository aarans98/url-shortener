package com.urlshortener.server;

import com.urlshortener.AppConfig;
import com.urlshortener.Server;
import com.urlshortener.analytics.AnalyticsKafkaConfig;
import com.urlshortener.analytics.AnalyticsReadApi;
import com.urlshortener.analytics.AnalyticsSettings;
import com.urlshortener.analytics.NoOpAnalyticsPublisher;
import com.urlshortener.contracts.AnalyticsOverviewResponse;
import com.urlshortener.contracts.ApiError;
import com.urlshortener.contracts.ErrorResponse;
import com.urlshortener.controller.AnalyticsController;
import com.urlshortener.model.Result;
import com.urlshortener.controller.HealthController;
import com.urlshortener.controller.UrlController;
import com.urlshortener.interceptors.AuthFilter;
import com.urlshortener.interceptors.RateLimitFilter;
import com.urlshortener.instrumentation.InstrumentationService;
import com.urlshortener.instrumentation.MetricsRegistryFactory;
import com.urlshortener.repository.UrlRepository;
import com.urlshortener.repository.cache.CacheStore;
import com.urlshortener.service.AnalyticsService;
import com.urlshortener.service.ExpiredUrlCleanupJob;
import com.urlshortener.service.UrlService;
import com.urlshortener.utils.JsonUtils;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AnalyticsRoutesIntegrationTest {

    private static final int PORT = 18_081;
    private static final String USERNAME = "admin";
    private static final String PASSWORD = "secret";
    private static final String ANALYTICS_USERNAME = "analyst";
    private static final String ANALYTICS_PASSWORD = "analytics-secret";
    private static final String GENERATOR_AUTH = "Basic " + Base64.getEncoder()
            .encodeToString((USERNAME + ":" + PASSWORD).getBytes(StandardCharsets.UTF_8));
    private static final String ANALYTICS_AUTH = "Basic " + Base64.getEncoder()
            .encodeToString((ANALYTICS_USERNAME + ":" + ANALYTICS_PASSWORD).getBytes(StandardCharsets.UTF_8));
    private static final String WRONG_AUTH = "Basic " + Base64.getEncoder()
            .encodeToString((ANALYTICS_USERNAME + ":wrong").getBytes(StandardCharsets.UTF_8));
    private static final String OVERVIEW_PATH = "/v1/analytics/overview?from=2026-01-01&to=2026-01-31";

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private AnalyticsService analyticsService;
    private MetricsRegistryFactory.MetricsRuntime metricsRuntime;
    private Server server;

    @BeforeAll
    void startServer() {
        AppConfig config = new AppConfig(
                PORT,
                "jdbc:h2:mem:analytics-routes;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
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

        metricsRuntime = MetricsRegistryFactory.create();
        InstrumentationService instrumentation = new InstrumentationService(metricsRuntime.registry());
        UrlRepository persistence = mock(UrlRepository.class);
        CacheStore cache = mock(CacheStore.class);
        UrlService urlService = mock(UrlService.class);
        analyticsService = mock(AnalyticsService.class);
        AnalyticsController analyticsController = new AnalyticsController(analyticsService);

        server = new Server(
                config,
                new UrlController(urlService, config, new NoOpAnalyticsPublisher()),
                new HealthController(persistence, cache),
                new AuthFilter(config, instrumentation),
                new RateLimitFilter(config, instrumentation),
                cache,
                mock(HikariDataSource.class),
                new ExpiredUrlCleanupJob(persistence, config, instrumentation),
                instrumentation,
                metricsRuntime,
                new NoOpAnalyticsPublisher(),
                new AnalyticsReadApi(
                        analyticsController,
                        new AuthFilter(ANALYTICS_USERNAME, ANALYTICS_PASSWORD, instrumentation),
                        mock(HikariDataSource.class))
        );
        server.start();
    }

    @AfterAll
    void stopServer() {
        if (server != null) {
            server.close();
        }
        if (metricsRuntime != null) {
            metricsRuntime.close();
        }
    }

    @AfterEach
    void resetServiceMock() {
        reset(analyticsService);
    }

    @Test
    void rejectsAnalyticsRequestsWithoutBasicAuth() throws Exception {
        assertUnauthorized(get(OVERVIEW_PATH, null));
    }

    @Test
    void rejectsAnalyticsRequestsWithWrongBasicAuth() throws Exception {
        assertUnauthorized(get(OVERVIEW_PATH, WRONG_AUTH));
    }

    @Test
    void rejectsGeneratorCredentialsOnAnalyticsRoutes() throws Exception {
        assertUnauthorized(get(OVERVIEW_PATH, GENERATOR_AUTH));
    }

    @Test
    void returnsInternalErrorEnvelopeWhenServiceFails() throws Exception {
        doThrow(new IllegalStateException("analytics database unreachable"))
                .when(analyticsService).overview(any());

        HttpResponse<String> response = get(OVERVIEW_PATH, ANALYTICS_AUTH);

        assertThat(response.statusCode()).isEqualTo(500);
        ErrorResponse body = JsonUtils.read(response.body(), ErrorResponse.class);
        assertThat(body.success()).isFalse();
        assertThat(body.errors()).containsExactly(new ApiError("900500", "internal", "Internal server error"));
    }

    @Test
    void servesOverviewEnvelopeToAnalyticsAdmin() throws Exception {
        AnalyticsOverviewResponse body = new AnalyticsOverviewResponse(true,
                new AnalyticsOverviewResponse.Data("2026-01-01", "2026-01-31",
                        new AnalyticsOverviewResponse.Kpis(9, 3, 3), List.of()));
        when(analyticsService.overview(any())).thenReturn(Result.success(body));

        HttpResponse<String> response = get(OVERVIEW_PATH, ANALYTICS_AUTH);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo(JsonUtils.write(body));
    }

    @Test
    void returnsBadRequestEnvelopeForInvalidDates() throws Exception {
        HttpResponse<String> response = get("/v1/analytics/overview?from=2026-02-30&to=2026-01-31", ANALYTICS_AUTH);

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.body()).contains("\"900400\"");
    }

    private static void assertUnauthorized(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(401);
        ErrorResponse body = JsonUtils.read(response.body(), ErrorResponse.class);
        assertThat(body.success()).isFalse();
        assertThat(body.errors()).containsExactly(new ApiError("900401", "auth", "Unauthorized"));
    }

    private HttpResponse<String> get(String path, String authorization) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + PORT + path))
                .timeout(Duration.ofSeconds(5))
                .GET();
        if (authorization != null) {
            builder.header("Authorization", authorization);
        }
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }
}
