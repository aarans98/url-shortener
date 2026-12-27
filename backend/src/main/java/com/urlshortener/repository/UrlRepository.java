package com.urlshortener.repository;

import com.urlshortener.instrumentation.InstrumentationService;
import com.urlshortener.exception.IdempotencyConflictException;
import com.urlshortener.model.IdempotencyRecord;
import com.urlshortener.exception.RepositoryException;
import com.urlshortener.exception.ShortCodeCollisionException;
import com.urlshortener.model.UrlRecord;
import org.jdbi.v3.core.Jdbi;

import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;

public final class UrlRepository {

    private final Jdbi jdbi;
    private final InstrumentationService instrumentation;

    public UrlRepository(Jdbi jdbi) {
        this(jdbi, InstrumentationService.noop());
    }

    public UrlRepository(Jdbi jdbi, InstrumentationService instrumentation) {
        this.jdbi = jdbi;
        this.instrumentation = instrumentation;
    }

    public void insert(String shortCode, String actualUrl, Instant createdAt, Instant expiresAt) {
        try {
            jdbi.onDemand(UrlDBInterface.class).insert(shortCode, actualUrl, createdAt, expiresAt);
        } catch (Exception exception) {
            instrumentation.dbFailure("insert", exception);
            if (isUniqueViolation(exception)) {
                throw new ShortCodeCollisionException(shortCode, exception);
            }
            throw new RepositoryException("Failed to insert short url", exception);
        }
    }

    public Optional<IdempotencyRecord> findIdempotency(String principal, String idempotencyKey) {
        try {
            return jdbi.onDemand(UrlDBInterface.class).findIdempotency(principal, idempotencyKey);
        } catch (Exception exception) {
            instrumentation.dbFailure("find_idempotency", exception);
            throw new RepositoryException("Failed to find idempotency key", exception);
        }
    }

    public Optional<String> insertIdempotent(
            String principal,
            String idempotencyKey,
            String requestHash,
            String shortCode,
            String actualUrl,
            Instant createdAt,
            Instant expiresAt
    ) {
        try {
            return jdbi.inTransaction(handle -> {
                UrlDBInterface dao = handle.attach(UrlDBInterface.class);
                Optional<IdempotencyRecord> existing = dao.findIdempotency(principal, idempotencyKey);
                if (existing.isPresent()) {
                    return existingShortCode(existing.get(), requestHash);
                }

                int inserted = dao.insertIdempotency(principal, idempotencyKey, requestHash, shortCode, createdAt);
                if (inserted == 0) {
                    IdempotencyRecord winner = dao.findIdempotency(principal, idempotencyKey)
                            .orElseThrow(() -> new RepositoryException(
                                    "Idempotency key disappeared during concurrent insert", null));
                    return existingShortCode(winner, requestHash);
                }

                dao.insert(shortCode, actualUrl, createdAt, expiresAt);
                return Optional.empty();
            });
        } catch (IdempotencyConflictException exception) {
            throw exception;
        } catch (Exception exception) {
            instrumentation.dbFailure("insert_idempotent", exception);
            if (isUniqueViolation(exception)) {
                throw new ShortCodeCollisionException(shortCode, exception);
            }
            throw new RepositoryException("Failed to insert short url", exception);
        }
    }

    private static Optional<String> existingShortCode(IdempotencyRecord record, String requestHash) {
        if (!record.requestHash().equals(requestHash)) {
            throw new IdempotencyConflictException("Idempotency-Key reuse with different request");
        }
        return Optional.of(record.shortCode());
    }

    public Optional<UrlRecord> findActiveByShortCode(String shortCode) {
        try {
            return jdbi.onDemand(UrlDBInterface.class).findActiveByShortCode(shortCode);
        } catch (Exception exception) {
            instrumentation.dbFailure("find_active", exception);
            throw new RepositoryException("Failed to find active short url", exception);
        }
    }

    public int deleteExpired(int limit) {
        try {
            return jdbi.onDemand(UrlDBInterface.class).deleteExpired(limit);
        } catch (Exception exception) {
            instrumentation.dbFailure("delete_expired", exception);
            throw new RepositoryException("Failed to delete expired short urls", exception);
        }
    }

    public int deleteExpiredIdempotency(Instant cutoff) {
        try {
            return jdbi.onDemand(UrlDBInterface.class).deleteIdempotencyOlderThan(cutoff);
        } catch (Exception exception) {
            instrumentation.dbFailure("delete_expired_idempotency", exception);
            throw new RepositoryException("Failed to delete expired idempotency keys", exception);
        }
    }

    public boolean ping() {
        try {
            return jdbi.onDemand(UrlDBInterface.class).ping() == 1;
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
