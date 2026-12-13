package com.urlshortener.util;

import com.urlshortener.model.ApiException;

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
        return new ApiException(400, "901400", "url", "Missing mandatory field");
    }

    public static ApiException invalidUrlFormat() {
        return new ApiException(400, "900400", "url", "Invalid url format");
    }

    public static ApiException invalidUrlFormat(Throwable cause) {
        return new ApiException(400, "900400", "url", "Invalid url format", cause);
    }

    public static ApiException unauthorized() {
        return new ApiException(401, "900401", "auth", "Unauthorized");
    }

    public static ApiException shortUrlNotFound() {
        return new ApiException(404, "900404", "url", "Short url not found or expired");
    }

    public static ApiException routeNotFound() {
        return new ApiException(404, "900404", "route", "Route not found");
    }

    public static ApiException rateLimitExceeded() {
        return new ApiException(429, "900429", "rate_limit", "Too many requests");
    }

    public static ApiException payloadTooLarge() {
        return new ApiException(413, "900413", "request", "Request body too large");
    }

    public static ApiException invalidIdempotencyKey() {
        return new ApiException(400, "902400", "idempotency_key", "Invalid Idempotency-Key");
    }

    public static ApiException idempotencyConflict() {
        return new ApiException(409, "900409", "idempotency_key", "Idempotency-Key reuse with different request");
    }

    public static ApiException idempotencyConflict(Throwable cause) {
        return new ApiException(409, "900409", "idempotency_key",
                "Idempotency-Key reuse with different request", cause);
    }

    public static ApiException internalServerError() {
        return new ApiException(500, "900500", "internal", "Internal server error");
    }
}
