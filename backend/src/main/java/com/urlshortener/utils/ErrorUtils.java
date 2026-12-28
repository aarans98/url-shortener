package com.urlshortener.utils;

import com.urlshortener.exception.ApiException;

import static com.urlshortener.constants.ErrorConstant.IDEMPOTENCY_CONFLICT_ERROR_CODE;
import static com.urlshortener.constants.ErrorConstant.INTERNAL_SERVER_ERROR_CODE;
import static com.urlshortener.constants.ErrorConstant.INVALID_FORMAT_ERROR_CODE;
import static com.urlshortener.constants.ErrorConstant.INVALID_IDEMPOTENCY_KEY_ERROR_CODE;
import static com.urlshortener.constants.ErrorConstant.MISSING_MANDATORY_FIELD_ERROR_CODE;
import static com.urlshortener.constants.ErrorConstant.NOT_FOUND_ERROR_CODE;
import static com.urlshortener.constants.ErrorConstant.PAYLOAD_TOO_LARGE_ERROR_CODE;
import static com.urlshortener.constants.ErrorConstant.RATE_LIMIT_EXCEEDED_ERROR_CODE;
import static com.urlshortener.constants.ErrorConstant.UNAUTHORIZED_ERROR_CODE;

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

    public static ApiException invalidExpiryTime() {
        return new ApiException(400, "900400", "expires_at", "Invalid expiry time");
    }

    public static ApiException invalidExpiryTime(Throwable cause) {
        return new ApiException(400, "900400", "expires_at", "Invalid expiry time", cause);
    }

    public static ApiException expiryMustBeInFuture() {
        return new ApiException(400, "900400", "expires_at", "Expiry time must be in the future");
    }

    public static ApiException expiryTooFar() {
        return new ApiException(400, "900400", "expires_at", "Expiry time cannot exceed 30 days");
    }

    public static ApiException invalidCustomShortCode() {
        return new ApiException(400, "900400", "short_code", "Invalid custom short code");
    }

    public static ApiException customShortCodeTaken() {
        return new ApiException(409, "900409", "short_code", "Custom short code already in use");
    }

    public static ApiException customShortCodeTaken(Throwable cause) {
        return new ApiException(409, "900409", "short_code", "Custom short code already in use", cause);
    }

    public static ApiException analyticsDateFormat() {
        return new ApiException(400, INVALID_FORMAT_ERROR_CODE, "date_range", "Date must be YYYY-MM-DD");
    }

    public static ApiException analyticsDateOrder() {
        return new ApiException(400, INVALID_FORMAT_ERROR_CODE, "date_range", "from must not be after to");
    }

    public static ApiException analyticsDateRangeTooLarge(int maxDays) {
        return new ApiException(400, INVALID_FORMAT_ERROR_CODE, "date_range",
                "Date range exceeds " + maxDays + " days");
    }

    public static ApiException analyticsDimension() {
        return new ApiException(400, INVALID_FORMAT_ERROR_CODE, "dim",
                "Dimension must be device_type, os_type, or browser");
    }

    public static ApiException analyticsPage() {
        return new ApiException(400, INVALID_FORMAT_ERROR_CODE, "page", "Page must be an integer of at least 1");
    }

    public static ApiException analyticsSize() {
        return new ApiException(400, INVALID_FORMAT_ERROR_CODE, "size", "Size must be an integer from 1 to 100");
    }

    public static ApiException analyticsShortCodeNotFound() {
        return new ApiException(404, NOT_FOUND_ERROR_CODE, "short_code", "Short code not found");
    }

    public static ApiException internalServerError() {
        return new ApiException(500, INTERNAL_SERVER_ERROR_CODE, "internal", "Internal server error");
    }
}
