package com.urlshortener.exception;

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
