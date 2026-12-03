package com.urlshortener.exception;

/**
 * Wraps infrastructure failures from the persistence layer so callers do not
 * depend on JDBI or JDBC exception types.
 */
public final class RepositoryException extends RuntimeException {

    public RepositoryException(String message, Throwable cause) {
        super(message, cause);
    }
}
