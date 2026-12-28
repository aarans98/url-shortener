package com.urlshortener;

import com.urlshortener.analytics.AnalyticsPublisher;
import com.urlshortener.analytics.AnalyticsReadApi;
import com.urlshortener.controller.AnalyticsController;
import com.urlshortener.controller.HealthController;
import com.urlshortener.controller.UrlController;
import com.urlshortener.interceptors.AuthFilter;
import com.urlshortener.interceptors.RateLimitFilter;
import com.urlshortener.interceptors.WideEventFilter;
import com.urlshortener.interceptors.HttpMetricsFilter;
import com.urlshortener.instrumentation.InstrumentationService;
import com.urlshortener.instrumentation.MetricsRegistryFactory;
import com.urlshortener.repository.cache.CacheStore;
import com.urlshortener.exception.ErrorHandler;
import com.urlshortener.service.ExpiredUrlCleanupJob;
import com.urlshortener.transformers.HttpResponseTransformer;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicBoolean;

import static spark.Spark.after;
import static spark.Spark.afterAfter;
import static spark.Spark.awaitInitialization;
import static spark.Spark.before;
import static spark.Spark.get;
import static spark.Spark.ipAddress;
import static spark.Spark.options;
import static spark.Spark.path;
import static spark.Spark.port;
import static spark.Spark.post;
import static spark.Spark.stop;
import static spark.Spark.threadPool;

public final class Server implements AutoCloseable {

    private static final Logger LOGGER = LoggerFactory.getLogger(Server.class);

    private final AppConfig config;
    private final UrlController urlController;
    private final HealthController healthController;
    private final AuthFilter authFilter;
    private final RateLimitFilter rateLimitFilter;
    private final CacheStore cacheStore;
    private final HikariDataSource dataSource;
    private final ExpiredUrlCleanupJob cleanupJob;
    private final InstrumentationService instrumentation;
    private final MetricsRegistryFactory.MetricsRuntime metricsRuntime;
    private final AnalyticsPublisher analytics;
    private final AnalyticsReadApi analyticsRead;
    private final ErrorHandler errorHandler;
    private final HttpResponseTransformer analyticsResponses;
    private final AtomicBoolean closed = new AtomicBoolean(false);

    public Server(
            AppConfig config,
            UrlController urlController,
            HealthController healthController,
            AuthFilter authFilter,
            RateLimitFilter rateLimitFilter,
            CacheStore cacheStore,
            HikariDataSource dataSource,
            ExpiredUrlCleanupJob cleanupJob,
            InstrumentationService instrumentation,
            MetricsRegistryFactory.MetricsRuntime metricsRuntime,
            AnalyticsPublisher analytics,
            AnalyticsReadApi analyticsRead
    ) {
        this.config = config;
        this.urlController = urlController;
        this.healthController = healthController;
        this.authFilter = authFilter;
        this.rateLimitFilter = rateLimitFilter;
        this.cacheStore = cacheStore;
        this.dataSource = dataSource;
        this.cleanupJob = cleanupJob;
        this.instrumentation = instrumentation;
        this.metricsRuntime = metricsRuntime;
        this.analytics = analytics;
        this.analyticsRead = analyticsRead;
        this.errorHandler = new ErrorHandler(instrumentation);
        this.analyticsResponses = new HttpResponseTransformer(instrumentation);
    }

    public void start() {
        configureHttp();
        errorHandler.register();
        configureRoutes();

        awaitInitialization();
        LOGGER.info("URL shortener API listening on port {}", config.port());
        LOGGER.info("Public short URL base: {}", config.publicBaseUrl());
    }

    private void configureHttp() {
        ipAddress("0.0.0.0");
        port(config.port());
        threadPool(200, 8, 60_000);

        WideEventFilter wideEvent = new WideEventFilter();
        HttpMetricsFilter httpMetrics = new HttpMetricsFilter(instrumentation);
        before((request, response) -> {
            wideEvent.before(request, response);
            httpMetrics.before(request, response);
        });
        after((request, response) -> {
            httpMetrics.after(request, response);
            wideEvent.after(request, response);
        });
        afterAfter((request, response) -> wideEvent.clear());

        configureCors();
    }

    private void configureRoutes() {
        path("/v1", () -> {
            before("/generate", rateLimitFilter);
            before("/generate", authFilter);
            post("/generate", urlController::generate);

            path("/short-url", () -> get("/:id", urlController::redirect));
        });

        configureAnalyticsRoutes(analyticsRead.controller(), analyticsRead.adminAuthFilter());

        get("/health", healthController::check);
        get("/metrics", (request, response) -> {
            response.type(MetricsRegistryFactory.PROMETHEUS_CONTENT_TYPE);
            return metricsRuntime.registry().scrape();
        });
        get("/:id", urlController::redirect);
        get("/*", errorHandler::notFound);
    }

    private void configureAnalyticsRoutes(AnalyticsController controller, AuthFilter adminAuthFilter) {
        path("/v1/analytics", () -> {
            before("/*", adminAuthFilter);
            get("/overview", analyticsResponses.transform(AnalyticsController.ENDPOINT_OVERVIEW, controller::overview));
            get("/links", analyticsResponses.transform(AnalyticsController.ENDPOINT_LINKS, controller::links));
            get("/breakdown", analyticsResponses.transform(AnalyticsController.ENDPOINT_BREAKDOWN, controller::breakdown));
            get("/heatmap", analyticsResponses.transform(AnalyticsController.ENDPOINT_HEATMAP, controller::heatmap));
        });
    }

    private void configureCors() {
        before((request, response) -> {
            response.header("Access-Control-Allow-Origin", config.corsAllowedOrigin());
            response.header("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
            response.header("Access-Control-Allow-Headers", "Authorization, Content-Type");
            response.header("Access-Control-Max-Age", "86400");
            response.header("Vary", "Origin");
        });

        options("/*", (request, response) -> {
            response.status(204);
            return "";
        });
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        LOGGER.info("Shutting down URL shortener API");
        stop();
        analytics.close();
        analyticsRead.close();
        cleanupJob.close();
        cacheStore.close();
        dataSource.close();
        metricsRuntime.close();
    }
}
