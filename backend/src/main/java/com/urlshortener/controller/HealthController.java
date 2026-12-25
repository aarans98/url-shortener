package com.urlshortener.controller;

import com.urlshortener.contracts.HealthResponse;
import com.urlshortener.repository.cache.CacheStore;
import com.urlshortener.repository.UrlRepository;
import com.urlshortener.utils.JsonUtils;
import spark.Request;
import spark.Response;

public final class HealthController {

    private static final String STATUS_UP = "UP";
    private static final String STATUS_DEGRADED = "DEGRADED";
    private static final String STATUS_DOWN = "DOWN";

    private final UrlRepository persistence;
    private final CacheStore cache;

    public HealthController(UrlRepository persistence, CacheStore cache) {
        this.persistence = persistence;
        this.cache = cache;
    }

    public Object check(Request request, Response response) {
        boolean databaseUp = persistence.ping();
        boolean cacheUp = cache.ping();

        String status = databaseUp
                ? (cacheUp ? STATUS_UP : STATUS_DEGRADED)
                : STATUS_DOWN;

        response.type("application/json");
        response.status(databaseUp ? 200 : 503);
        return JsonUtils.write(new HealthResponse(
                status,
                databaseUp ? STATUS_UP : STATUS_DOWN,
                cacheUp ? STATUS_UP : STATUS_DOWN
        ));
    }
}
