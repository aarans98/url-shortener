package com.urlshortener.server;

import com.urlshortener.api.dto.ErrorResponse;
import com.urlshortener.cache.CacheStore;
import com.urlshortener.config.AppConfig;
import com.urlshortener.exception.ApiException;
import com.urlshortener.server.controller.HealthController;
import com.urlshortener.server.controller.UrlController;
import com.urlshortener.server.filter.AuthFilter;
import com.urlshortener.service.ExpiredUrlCleanupJob;
import com.urlshortener.util.Json;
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
        ipAddress("0.0.0.0");
        port(config.port());
        threadPool(200, 8, 60_000);

        configureCors();

        // Authentication applies to writes only. Redirects stay public so a
        // browser click works without custom headers.
        before("/v1/generate", authFilter);

        post("/v1/generate", urlController::generate);

        // Canonical redirect route, plus the spelling from the original brief
        // and the short share format {host}/{code}.
        get("/v1/short-url/:id", urlController::redirect);
        get("/v1/shotr-url/:id", urlController::redirect);
        get("/health", healthController::check);
        get("/:id", urlController::redirect);

        get("/*", Server::notFound);

        exception(ApiException.class, (exception, request, response) -> {
            ApiException apiException = (ApiException) exception;
            ErrorWriter.write(
                    response,
                    apiException.status(),
                    apiException.code(),
                    apiException.entity(),
                    apiException.reason()
            );
        });

        exception(Exception.class, (exception, request, response) -> {
            LOGGER.error("Unhandled error for {} {}", request.requestMethod(), request.pathInfo(), exception);
            ErrorWriter.write(response, 500, "900500", "internal", "Internal server error");
        });

        awaitInitialization();
        LOGGER.info("URL shortener API listening on port {}", config.port());
        LOGGER.info("Public short URL base: {}", config.publicBaseUrl());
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
        response.status(404);
        response.type("application/json");
        return Json.write(ErrorResponse.of("900404", "route", "Route not found"));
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
