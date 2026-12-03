package com.urlshortener.exception;

/**
 * Raised when the unique index on {@code urls.short_code} rejects an insert.
 * The service retries with a newly generated code.
 */
public final class ShortCodeCollisionException extends RuntimeException {

    private final String shortCode;

    public ShortCodeCollisionException(String shortCode, Throwable cause) {
        super("Short code already exists: " + shortCode, cause);
        this.shortCode = shortCode;
    }

    public String shortCode() {
        return shortCode;
    }
}
