package com.urlshortener;

import com.urlshortener.config.AppConfig;
import com.urlshortener.controller.HealthController;
import com.urlshortener.controller.UrlController;
import com.urlshortener.filter.AuthFilter;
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
    private final CacheStore cacheStore;
    private final HikariDataSource dataSource;
    private final ExpiredUrlCleanupJob cleanupJob;
    private final AtomicBoolean closed = new AtomicBoolean(false);

    public Server(
            AppConfig config,
            UrlController urlController,
            HealthController healthController,
            AuthFilter authFilter,
            CacheStore cacheStore,
            HikariDataSource dataSource,
            ExpiredUrlCleanupJob cleanupJob
    ) {
        this.config = config;
        this.urlController = urlController;
        this.healthController = healthController;
        this.authFilter = authFilter;
        this.cacheStore = cacheStore;
        this.dataSource = dataSource;
        this.cleanupJob = cleanupJob;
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
        configureCors();
    }

    private void configureRoutes() {
        path("/v1", () -> {
            // Authentication applies to writes only. Redirects stay public so
            // a browser click works without custom headers.
            before("/generate", authFilter);
            post("/generate", urlController::generate);

            // Canonical redirect route, plus the spelling from the original
            // brief. The share format {host}/{code} is registered at the root.
            path("/short-url", () -> get("/:id", urlController::redirect));
            path("/shotr-url", () -> get("/:id", urlController::redirect));
        });

        get("/health", healthController::check);
        get("/:id", urlController::redirect);
        get("/*", Server::notFound);
    }

    private void configureErrorHandling() {
        exception(ApiException.class, (exception, request, response) ->
                ErrorWriter.write(response, (ApiException) exception)
        );

        exception(Exception.class, (exception, request, response) -> {
            LOGGER.error("Unhandled error for {} {}", request.requestMethod(), request.pathInfo(), exception);
            ErrorWriter.write(response, ErrorUtils.internalServerError());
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

    private static Object notFound(Request request, Response response) {
        return ErrorWriter.write(response, ErrorUtils.routeNotFound());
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
    }
}
