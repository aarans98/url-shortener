package com.urlshortener.analytics.worker.repository;

public final class AnalyticsWriteException extends RuntimeException {

    public AnalyticsWriteException(String message, Throwable cause) {
        super(message, cause);
    }
}
