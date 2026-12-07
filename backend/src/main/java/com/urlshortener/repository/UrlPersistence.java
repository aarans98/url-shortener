package com.urlshortener.repository;

import com.urlshortener.metrics.InstrumentationService;
import com.urlshortener.model.UrlRecord;
import com.urlshortener.model.RepositoryException;
import com.urlshortener.model.ShortCodeCollisionException;
import org.jdbi.v3.core.Jdbi;

import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;

/**
 * Thin gateway around the JDBI SqlObject. Every call follows the same shape:
 * obtain an on-demand repository, execute one query, and translate low-level
 * failures into domain exceptions.
 *
 * <p>JDBI on-demand objects are cheap handles, not connection pools, so creating
 * one per call is the intended usage.</p>
 */
public final class UrlPersistence {

    private final Jdbi jdbi;
    private final InstrumentationService instrumentation;

    public UrlPersistence(Jdbi jdbi) {
        this(jdbi, InstrumentationService.noop());
    }

    public UrlPersistence(Jdbi jdbi, InstrumentationService instrumentation) {
        this.jdbi = jdbi;
        this.instrumentation = instrumentation;
    }

    public void insert(String shortCode, String actualUrl, Instant createdAt, Instant expiresAt) {
        try {
            UrlRepository repository = jdbi.onDemand(UrlRepository.class);
            repository.insert(shortCode, actualUrl, createdAt, expiresAt);
        } catch (Exception exception) {
            instrumentation.dbFailure("insert", exception);
            if (isUniqueViolation(exception)) {
                throw new ShortCodeCollisionException(shortCode, exception);
            }
            throw new RepositoryException("Failed to insert short url", exception);
        }
    }

    public Optional<UrlRecord> findActiveByShortCode(String shortCode) {
        try {
            UrlRepository repository = jdbi.onDemand(UrlRepository.class);
            return repository.findActiveByShortCode(shortCode);
        } catch (Exception exception) {
            instrumentation.dbFailure("find_active", exception);
            throw new RepositoryException("Failed to find active short url", exception);
        }
    }

    public int deleteExpired(int limit) {
        try {
            UrlRepository repository = jdbi.onDemand(UrlRepository.class);
            return repository.deleteExpired(limit);
        } catch (Exception exception) {
            instrumentation.dbFailure("delete_expired", exception);
            throw new RepositoryException("Failed to delete expired short urls", exception);
        }
    }

    public boolean ping() {
        try {
            UrlRepository repository = jdbi.onDemand(UrlRepository.class);
            return repository.ping() == 1;
        } catch (Exception exception) {
            instrumentation.dbFailure("ping", exception);
            return false;
        }
    }

    private static boolean isUniqueViolation(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof SQLException sqlException
                    && "23505".equals(sqlException.getSQLState())) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}
