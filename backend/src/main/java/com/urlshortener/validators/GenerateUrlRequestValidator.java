package com.urlshortener.validators;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.urlshortener.contracts.GenerateUrlRequest;
import com.urlshortener.utils.ErrorUtils;
import com.urlshortener.utils.JsonUtils;
import spark.Request;
import spark.utils.StringUtils;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.regex.Pattern;

/**
 * Validates the transport-level and payload-level requirements of
 * {@code POST /v1/generate}. Keeps the controller focused on orchestration and
 * groups every rejection for this endpoint in one place.
 */
public final class GenerateUrlRequestValidator {

    private static final long MAX_EXPIRY_DAYS = 30L;
    private static final Pattern INTEGRAL_NUMBER = Pattern.compile("-?(0|[1-9]\\d*)");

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
        JsonObject node = requireObject(parseNode(body));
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

    private static JsonElement parseNode(String body) {
        try {
            return JsonUtils.readTree(body);
        } catch (IOException exception) {
            throw ErrorUtils.invalidUrlFormat(exception);
        }
    }

    private static JsonObject requireObject(JsonElement node) {
        if (node == null || node.isJsonNull()) {
            throw ErrorUtils.missingMandatoryField();
        }

        if (!node.isJsonObject()) {
            throw ErrorUtils.invalidUrlFormat();
        }
        return node.getAsJsonObject();
    }

    private static String requireUrl(JsonObject node) {
        JsonElement urlNode = node.get("url");
        if (urlNode == null || urlNode.isJsonNull()) {
            throw ErrorUtils.missingMandatoryField();
        }

        if (!isString(urlNode)) {
            throw ErrorUtils.invalidUrlFormat();
        }

        String url = urlNode.getAsString();
        if (StringUtils.isBlank(url)) {
            throw ErrorUtils.missingMandatoryField();
        }
        return url;
    }

    private static Long parseExpiresAt(JsonObject node) {
        JsonElement value = node.get("expires_at");
        if (value == null || value.isJsonNull()) {
            return null;
        }

        if (!isIntegral(value)) {
            throw ErrorUtils.invalidExpiryTime();
        }

        return new BigInteger(value.getAsString()).longValue();
    }

    private static String parseCustomCode(JsonObject node) {
        JsonElement value = node.get("custom_code");
        if (value == null || value.isJsonNull()) {
            return null;
        }

        if (!isString(value)) {
            throw ErrorUtils.invalidCustomShortCode();
        }

        String trimmed = value.getAsString().trim();
        if (trimmed.isEmpty()) {
            throw ErrorUtils.invalidCustomShortCode();
        }

        return trimmed;
    }

    private static boolean isString(JsonElement value) {
        return value.isJsonPrimitive() && value.getAsJsonPrimitive().isString();
    }

    private static boolean isIntegral(JsonElement value) {
        return value.isJsonPrimitive()
                && value.getAsJsonPrimitive().isNumber()
                && INTEGRAL_NUMBER.matcher(value.getAsString()).matches();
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
