package com.urlshortener.validator;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.urlshortener.api.dto.GenerateUrlRequest;
import com.urlshortener.util.ErrorUtils;
import com.urlshortener.util.Json;
import spark.Request;
import spark.utils.StringUtils;

import java.nio.charset.StandardCharsets;

/**
 * Validates the transport-level and payload-level requirements of
 * {@code POST /v1/generate}. Keeps the controller focused on orchestration and
 * groups every rejection for this endpoint in one place.
 */
public final class GenerateUrlRequestValidator {

    private final int maxRequestBodyBytes;

    public GenerateUrlRequestValidator(int maxRequestBodyBytes) {
        this.maxRequestBodyBytes = maxRequestBodyBytes;
    }

    public GenerateUrlRequest validate(Request request) {
        String body = requireBodyWithinLimit(request);
        GenerateUrlRequest payload = parse(body);
        requireUrl(payload);
        return payload;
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

    private static GenerateUrlRequest parse(String body) {
        try {
            return Json.read(body, GenerateUrlRequest.class);
        } catch (JsonProcessingException exception) {
            throw ErrorUtils.invalidUrlFormat(exception);
        }
    }

    private static void requireUrl(GenerateUrlRequest payload) {
        if (payload == null || StringUtils.isBlank(payload.url())) {
            throw ErrorUtils.missingMandatoryField();
        }
    }
}
