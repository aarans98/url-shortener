package com.urlshortener.controller;

import com.urlshortener.contracts.GenerateUrlRequest;
import com.urlshortener.contracts.GenerateUrlResponse;
import com.urlshortener.AppConfig;
import com.urlshortener.analytics.AnalyticsPublisher;
import com.urlshortener.service.UrlService;
import com.urlshortener.utils.ErrorUtils;
import com.urlshortener.utils.JsonUtils;
import com.urlshortener.validators.GenerateUrlRequestValidator;
import spark.Request;
import spark.Response;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Base64;
import java.util.Optional;

public final class UrlController {

    private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 128;

    private final UrlService urlService;
    private final GenerateUrlRequestValidator requestValidator;
    private final AnalyticsPublisher analytics;

    public UrlController(UrlService urlService, AppConfig config, AnalyticsPublisher analytics) {
        this.urlService = urlService;
        this.requestValidator = new GenerateUrlRequestValidator(config.maxRequestBodyBytes(), Clock.systemUTC());
        this.analytics = analytics;
    }

    public Object generate(Request request, Response response) {
        response.type("application/json");

        GenerateUrlRequest payload = requestValidator.validate(request);
        String idempotencyKey = normalizeIdempotencyKey(request.headers("Idempotency-Key"));
        String principal = resolvePrincipal(request.headers("Authorization"));
        String shortUrl = urlService.generate(payload, principal, idempotencyKey);
        String body = JsonUtils.write(GenerateUrlResponse.of(shortUrl));
        analytics.linkCreated(shortCodeOf(shortUrl), principal, payload.url());
        return body;
    }

    private static String shortCodeOf(String shortUrl) {
        return shortUrl.substring(shortUrl.lastIndexOf('/') + 1);
    }

    private static String normalizeIdempotencyKey(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw ErrorUtils.invalidIdempotencyKey();
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c < 0x20 || c == 0x7f) {
                throw ErrorUtils.invalidIdempotencyKey();
            }
        }
        return trimmed;
    }

    private static String resolvePrincipal(String authorization) {
        if (authorization == null || !authorization.regionMatches(true, 0, "Basic ", 0, 6)) {
            return "anonymous";
        }
        try {
            String decoded = new String(Base64.getDecoder().decode(authorization.substring(6).trim()), StandardCharsets.UTF_8);
            int idx = decoded.indexOf(':');
            String username = idx >= 0 ? decoded.substring(0, idx) : decoded;
            return username.isBlank() ? "anonymous" : username;
        } catch (IllegalArgumentException e) {
            return "anonymous";
        }
    }

    public Object redirect(Request request, Response response) {
        String shortCode = request.params(":id");
        Optional<String> destination = urlService.resolve(shortCode);

        if (destination.isEmpty()) {
            response.header("Cache-Control", "no-store");
            analytics.linkNotFound(shortCode);
            throw ErrorUtils.shortUrlNotFound();
        }

        response.status(302);
        response.header("Location", destination.get());
        response.header("Cache-Control", "no-store");
        analytics.linkRedirected(shortCode, destination.get(), request.ip(), request.headers("User-Agent"));
        return "";
    }
}
