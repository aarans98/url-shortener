package com.urlshortener;

import com.urlshortener.config.AppConfig;
import com.urlshortener.controller.HealthController;
import com.urlshortener.controller.UrlController;
import com.urlshortener.filter.AuthFilter;
import com.urlshortener.filter.RateLimitFilter;
import com.urlshortener.logging.RequestLoggingFilter;
import com.urlshortener.metrics.HttpMetricsFilter;
import com.urlshortener.metrics.HttpRoutes;
import com.urlshortener.metrics.InstrumentationService;
import com.urlshortener.metrics.MetricsRegistryFactory;
import com.urlshortener.model.ApiException;
import com.urlshortener.repository.cache.CacheStore;
import com.urlshortener.service.ExpiredUrlCleanupJob;
import com.urlshortener.util.ErrorUtils;
import com.urlshortener.util.ErrorWriter;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import spark.Request;
import spark.Response;

import java.util.concurrent.atomic.AtomicBoolean;

import static spark.Spark.after;
import static spark.Spark.afterAfter;
import static spark.Spark.awaitInitialization;
import static spark.Spark.before;
import static spark.Spark.exception;
import static spark.Spark.get;
import static spark.Spark.ipAddress;
import static spark.Spark.options;
import static spark.Spark.path;
import static spark.Spark.port;
import static spark.Spark.post;
import static spark.Spark.stop;
import static spark.Spark.threadPool;

/**
 * HTTP layer. This class knows about routes, filters and HTTP status codes; it
 * delegates all business behaviour to controllers/services.
 */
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
            MetricsRegistryFactory.MetricsRuntime metricsRuntime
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
    }

    // Backward-compatible constructor (no rate limit filter).
    public Server(
            AppConfig config,
            UrlController urlController,
            HealthController healthController,
            AuthFilter authFilter,
            CacheStore cacheStore,
            HikariDataSource dataSource,
            ExpiredUrlCleanupJob cleanupJob,
            InstrumentationService instrumentation,
            MetricsRegistryFactory.MetricsRuntime metricsRuntime
    ) {
        this(config, urlController, healthController, authFilter,
                new RateLimitFilter(config, instrumentation),
                cacheStore, dataSource, cleanupJob, instrumentation, metricsRuntime);
    }

    public void start() {
        configureHttp();
        configureErrorHandling();
        configureRoutes();

        awaitInitialization();
        LOGGER.info("URL shortener API listening on port {}", config.port());
        LOGGER.info("Public short URL base: {}", config.publicBaseUrl());
    }

    private void configureHttp() {
        ipAddress("0.0.0.0");
        port(config.port());
        threadPool(200, 8, 60_000);

        RequestLoggingFilter requestLogging = new RequestLoggingFilter();
        HttpMetricsFilter httpMetrics = new HttpMetricsFilter(instrumentation);
        before((request, response) -> {
            requestLogging.before(request, response);
            httpMetrics.before(request, response);
        });
        after((request, response) -> {
            httpMetrics.after(request, response);
            requestLogging.after(request, response);
        });
        afterAfter((request, response) -> requestLogging.clear());

        configureCors();
    }

    private void configureRoutes() {
        path("/v1", () -> {
            // Rate limit then authenticate writes. Redirects stay public.
            before("/generate", rateLimitFilter);
            before("/generate", authFilter);
            post("/generate", urlController::generate);

            // Canonical redirect route. The share format {host}/{code} is
            // registered at the root.
            path("/short-url", () -> get("/:id", urlController::redirect));
        });

        get("/health", healthController::check);
        get("/metrics", (request, response) -> {
            response.type(MetricsRegistryFactory.PROMETHEUS_CONTENT_TYPE);
            return metricsRuntime.registry().scrape();
        });
        get("/:id", urlController::redirect);
        get("/*", this::notFound);
    }

    private void configureErrorHandling() {
        exception(ApiException.class, (exception, request, response) -> {
            ApiException apiException = (ApiException) exception;
            instrumentation.httpRequestFailed(
                    request.requestMethod(),
                    HttpRoutes.normalize(request.pathInfo()),
                    apiException.status(),
                    apiException.code(),
                    apiException.entity(),
                    apiException.reason()
            );
            ErrorWriter.write(response, apiException);
        });

        exception(Exception.class, (exception, request, response) -> {
            ApiException apiException = ErrorUtils.internalServerError();
            instrumentation.httpRequestFailed(
                    request.requestMethod(),
                    HttpRoutes.normalize(request.pathInfo()),
                    apiException.status(),
                    apiException.code(),
                    apiException.entity(),
                    apiException.reason()
            );
            LOGGER.error("Unhandled error for {} {}", request.requestMethod(), request.pathInfo(), exception);
            ErrorWriter.write(response, apiException);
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

    private Object notFound(Request request, Response response) {
        ApiException error = ErrorUtils.routeNotFound();
        instrumentation.httpRequestFailed(
                request.requestMethod(),
                HttpRoutes.normalize(request.pathInfo()),
                error.status(),
                error.code(),
                error.entity(),
                error.reason()
        );
        return ErrorWriter.write(response, error);
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        LOGGER.info("Shutting down URL shortener API");
        stop();
        cleanupJob.close();
        cacheStore.close();
        dataSource.close();
        metricsRuntime.close();
    }
}
