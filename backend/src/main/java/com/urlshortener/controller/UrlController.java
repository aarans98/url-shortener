package com.urlshortener.controller;

import com.urlshortener.api.dto.GenerateUrlRequest;
import com.urlshortener.api.dto.GenerateUrlResponse;
import com.urlshortener.config.AppConfig;
import com.urlshortener.service.UrlService;
import com.urlshortener.util.ErrorUtils;
import com.urlshortener.util.Json;
import com.urlshortener.validator.GenerateUrlRequestValidator;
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

    public UrlController(UrlService urlService, AppConfig config) {
        this(urlService, config, Clock.systemUTC());
    }

    public UrlController(UrlService urlService, AppConfig config, Clock clock) {
        this.urlService = urlService;
        this.requestValidator = new GenerateUrlRequestValidator(config.maxRequestBodyBytes(), clock);
    }

    public Object generate(Request request, Response response) {
        response.type("application/json");

        GenerateUrlRequest payload = requestValidator.validate(request);
        String idempotencyKey = normalizeIdempotencyKey(request.headers("Idempotency-Key"));
        String principal = resolvePrincipal(request.headers("Authorization"));
        // custom_code and expires_at are validated (plan 02); service wiring is plan 03.
        String shortUrl = urlService.generate(payload.url(), principal, idempotencyKey);
        return Json.write(GenerateUrlResponse.of(shortUrl));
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
            throw ErrorUtils.shortUrlNotFound();
        }

        response.status(302);
        response.header("Location", destination.get());
        // A browser must revalidate so an expired link cannot be used forever
        // from a local cache.
        response.header("Cache-Control", "no-store");
        return "";
    }
}
