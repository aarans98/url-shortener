package com.urlshortener.util;

import com.urlshortener.model.ApiException;

import static com.urlshortener.constants.ErrorConstant.IDEMPOTENCY_CONFLICT_ERROR_CODE;
import static com.urlshortener.constants.ErrorConstant.INTERNAL_SERVER_ERROR_CODE;
import static com.urlshortener.constants.ErrorConstant.INVALID_FORMAT_ERROR_CODE;
import static com.urlshortener.constants.ErrorConstant.INVALID_IDEMPOTENCY_KEY_ERROR_CODE;
import static com.urlshortener.constants.ErrorConstant.MISSING_MANDATORY_FIELD_ERROR_CODE;
import static com.urlshortener.constants.ErrorConstant.NOT_FOUND_ERROR_CODE;
import static com.urlshortener.constants.ErrorConstant.PAYLOAD_TOO_LARGE_ERROR_CODE;
import static com.urlshortener.constants.ErrorConstant.RATE_LIMIT_EXCEEDED_ERROR_CODE;
import static com.urlshortener.constants.ErrorConstant.UNAUTHORIZED_ERROR_CODE;

/**
 * Central factory for expected API failures.
 *
 * <p>Keeping status, code, entity and message together here avoids scattering
 * the error contract across controllers, filters and validators.</p>
 */
public final class ErrorUtils {

    private ErrorUtils() {
    }

    public static ApiException missingMandatoryField() {
        return new ApiException(400, MISSING_MANDATORY_FIELD_ERROR_CODE, "url", "Missing mandatory field");
    }

    public static ApiException invalidUrlFormat() {
        return new ApiException(400, INVALID_FORMAT_ERROR_CODE, "url", "Invalid url format");
    }

    public static ApiException invalidUrlFormat(Throwable cause) {
        return new ApiException(400, INVALID_FORMAT_ERROR_CODE, "url", "Invalid url format", cause);
    }

    public static ApiException unauthorized() {
        return new ApiException(401, UNAUTHORIZED_ERROR_CODE, "auth", "Unauthorized");
    }

    public static ApiException shortUrlNotFound() {
        return new ApiException(404, NOT_FOUND_ERROR_CODE, "url", "Short url not found or expired");
    }

    public static ApiException routeNotFound() {
        return new ApiException(404, NOT_FOUND_ERROR_CODE, "route", "Route not found");
    }

    public static ApiException rateLimitExceeded() {
        return new ApiException(429, RATE_LIMIT_EXCEEDED_ERROR_CODE, "rate_limit", "Too many requests");
    }

    public static ApiException payloadTooLarge() {
        return new ApiException(413, PAYLOAD_TOO_LARGE_ERROR_CODE, "request", "Request body too large");
    }

    public static ApiException invalidIdempotencyKey() {
        return new ApiException(400, INVALID_IDEMPOTENCY_KEY_ERROR_CODE, "idempotency_key", "Invalid Idempotency-Key");
    }

    public static ApiException idempotencyConflict() {
        return new ApiException(409, IDEMPOTENCY_CONFLICT_ERROR_CODE, "idempotency_key", "Idempotency-Key reuse with different request");
    }

    public static ApiException idempotencyConflict(Throwable cause) {
        return new ApiException(409, IDEMPOTENCY_CONFLICT_ERROR_CODE, "idempotency_key",
                "Idempotency-Key reuse with different request", cause);
    }

    public static ApiException internalServerError() {
        return new ApiException(500, INTERNAL_SERVER_ERROR_CODE, "internal", "Internal server error");
    }
}
