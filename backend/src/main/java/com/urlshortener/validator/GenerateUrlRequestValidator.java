package com.urlshortener.validator;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.urlshortener.api.dto.GenerateUrlRequest;
import com.urlshortener.util.ErrorUtils;
import com.urlshortener.util.JsonUtils;
import spark.Request;
import spark.utils.StringUtils;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;

/**
 * Validates the transport-level and payload-level requirements of
 * {@code POST /v1/generate}. Keeps the controller focused on orchestration and
 * groups every rejection for this endpoint in one place.
 */
public final class GenerateUrlRequestValidator {

    private static final long MAX_EXPIRY_DAYS = 30L;

    private final int maxRequestBodyBytes;
    private final Clock clock;

    public GenerateUrlRequestValidator(int maxRequestBodyBytes) {
        this(maxRequestBodyBytes, Clock.systemUTC());
    }

    public GenerateUrlRequestValidator(int maxRequestBodyBytes, Clock clock) {
        this.maxRequestBodyBytes = maxRequestBodyBytes;
        this.clock = clock;
    }

    public GenerateUrlRequest validate(Request request) {
        String body = requireBodyWithinLimit(request);
        JsonNode node = parseNode(body);
        String url = requireUrl(node);
        Long expiresAt = parseExpiresAt(node);
        String customCode = parseCustomCode(node);
        validateExpiry(expiresAt);
        validateCustomCode(customCode);
        return new GenerateUrlRequest(url, customCode, expiresAt);
    }

    private String requireBodyWithinLimit(Request request) {
        byte[] raw = request.bodyAsBytes();
        if (raw != null && raw.length > maxRequestBodyBytes) {
            throw ErrorUtils.payloadTooLarge();
        }

        String body = raw == null ? request.body() : new String(raw, StandardCharsets.UTF_8);
        if (StringUtils.isBlank(body)) {
            throw ErrorUtils.missingMandatoryField();
        }

        return body;
    }

    private static JsonNode parseNode(String body) {
        try {
            return JsonUtils.readTree(body);
        } catch (JsonProcessingException exception) {
            throw ErrorUtils.invalidUrlFormat(exception);
        }
    }

    private static String requireUrl(JsonNode node) {
        if (node == null || node.isNull()) {
            throw ErrorUtils.missingMandatoryField();
        }

        if (!node.isObject()) {
            throw ErrorUtils.invalidUrlFormat();
        }

        JsonNode urlNode = node.get("url");
        if (urlNode == null || urlNode.isNull()) {
            throw ErrorUtils.missingMandatoryField();
        }

        if (!urlNode.isTextual() || StringUtils.isBlank(urlNode.asText())) {
            // Blank string is treated as missing; non-string is invalid format.
            if (urlNode.isTextual()) {
                throw ErrorUtils.missingMandatoryField();
            }
            throw ErrorUtils.invalidUrlFormat();
        }
        return urlNode.asText();
    }

    private static Long parseExpiresAt(JsonNode node) {
        JsonNode value = node.get("expires_at");
        if (value == null || value.isNull()) {
            return null;
        }

        if (!value.isIntegralNumber()) {
            throw ErrorUtils.invalidExpiryTime();
        }

        return value.longValue();
    }

    private static String parseCustomCode(JsonNode node) {
        JsonNode value = node.get("custom_code");
        if (value == null || value.isNull()) {
            return null;
        }

        if (!value.isTextual()) {
            throw ErrorUtils.invalidCustomShortCode();
        }

        String trimmed = value.asText().trim();
        if (trimmed.isEmpty()) {
            throw ErrorUtils.invalidCustomShortCode();
        }

        return trimmed;
    }

    private void validateExpiry(Long expiresAt) {
        if (expiresAt == null) {
            return;
        }
        Instant now = clock.instant();
        Instant requested;
        try {
            requested = Instant.ofEpochSecond(expiresAt);
        } catch (RuntimeException exception) {
            throw ErrorUtils.invalidExpiryTime(exception);
        }

        if (!requested.isAfter(now)) {
            throw ErrorUtils.expiryMustBeInFuture();
        }

        Instant max = now.plusSeconds(MAX_EXPIRY_DAYS * 24 * 60 * 60);
        if (requested.isAfter(max)) {
            throw ErrorUtils.expiryTooFar();
        }
    }

    private static void validateCustomCode(String customCode) {
        if (customCode == null) {
            return;
        }

        if (!CustomCodeValidator.isValid(customCode)) {
            throw ErrorUtils.invalidCustomShortCode();
        }
    }
}
