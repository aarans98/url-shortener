package com.urlshortener.exception;

/**
 * Raised when no unique code could be allocated after all retry attempts.
 */
public final class ShortCodeGenerationException extends RuntimeException {

    public ShortCodeGenerationException(String message) {
        super(message);
    }
}
