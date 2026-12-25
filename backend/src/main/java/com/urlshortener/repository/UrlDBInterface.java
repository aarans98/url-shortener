package com.urlshortener.repository;

import com.urlshortener.model.IdempotencyRecord;
import com.urlshortener.model.UrlRecord;
import com.urlshortener.repository.mapper.IdempotencyRecordMapper;
import com.urlshortener.repository.mapper.UrlMapper;
import org.jdbi.v3.sqlobject.config.RegisterRowMapper;
import org.jdbi.v3.sqlobject.customizer.Bind;
import org.jdbi.v3.sqlobject.statement.SqlQuery;
import org.jdbi.v3.sqlobject.statement.SqlUpdate;

import java.time.Instant;
import java.util.Optional;

/**
 * JDBI SqlObject interface. Contains SQL only; JDBI generates the implementation.
 * Each query declares its row mapper explicitly so the mapping contract is
 * visible at the call site.
 */
public interface UrlDBInterface {

    @SqlUpdate("""
            INSERT INTO urls (short_code, actual_url, created_at, expires_at)
            VALUES (:shortCode, :actualUrl, :createdAt, :expiresAt)
            """)
    void insert(
            @Bind("shortCode") String shortCode,
            @Bind("actualUrl") String actualUrl,
            @Bind("createdAt") Instant createdAt,
            @Bind("expiresAt") Instant expiresAt
    );

    @SqlQuery("""
            SELECT id, short_code, actual_url, created_at, expires_at
            FROM urls
            WHERE short_code = :shortCode
              AND expires_at > NOW()
            """)
    @RegisterRowMapper(UrlMapper.class)
    Optional<UrlRecord> findActiveByShortCode(@Bind("shortCode") String shortCode);

    /**
     * Deletes at most {@code limit} expired rows. Batching keeps autovacuum and
     * lock duration predictable when the table is large.
     */
    @SqlUpdate("""
            DELETE FROM urls
            WHERE id IN (
                SELECT id
                FROM urls
                WHERE expires_at <= NOW()
                ORDER BY expires_at
                LIMIT :limit
            )
            """)
    int deleteExpired(@Bind("limit") int limit);

    @SqlQuery("SELECT 1")
    int ping();

    /**
     * Inserts the reservation only when the key is free. The primary key stays
     * the authority: a concurrent insert can still win between this statement's
     * snapshot and the write, in which case the unique violation rolls the
     * transaction back and the service retries and reads the winner.
     */
    @SqlUpdate("""
            INSERT INTO url_generation_idempotency (principal, idempotency_key, request_hash, short_code, created_at)
            SELECT :principal, :idempotencyKey, :requestHash, :shortCode, :createdAt
            WHERE NOT EXISTS (
                SELECT 1
                FROM url_generation_idempotency
                WHERE principal = :principal
                  AND idempotency_key = :idempotencyKey
            )
            """)
    int insertIdempotency(
            @Bind("principal") String principal,
            @Bind("idempotencyKey") String idempotencyKey,
            @Bind("requestHash") String requestHash,
            @Bind("shortCode") String shortCode,
            @Bind("createdAt") Instant createdAt
    );

    @SqlQuery("""
            SELECT request_hash, short_code
            FROM url_generation_idempotency
            WHERE principal = :principal
              AND idempotency_key = :idempotencyKey
            """)
    @RegisterRowMapper(IdempotencyRecordMapper.class)
    Optional<IdempotencyRecord> findIdempotency(
            @Bind("principal") String principal,
            @Bind("idempotencyKey") String idempotencyKey
    );

    /**
     * Deletes keys older than the URL retention window. Those URLs have either
     * expired or already been reclaimed, so replaying the key would only return
     * a dead short code.
     */
    @SqlUpdate("""
            DELETE FROM url_generation_idempotency
            WHERE created_at <= :cutoff
            """)
    int deleteIdempotencyOlderThan(@Bind("cutoff") Instant cutoff);
}
