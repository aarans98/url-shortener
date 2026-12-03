package com.urlshortener.repository;

import com.urlshortener.domain.UrlRecord;
import org.jdbi.v3.sqlobject.config.RegisterRowMapper;
import org.jdbi.v3.sqlobject.customizer.Bind;
import org.jdbi.v3.sqlobject.statement.SqlQuery;
import org.jdbi.v3.sqlobject.statement.SqlUpdate;

import java.time.Instant;
import java.util.Optional;

/**
 * JDBI SqlObject repository. The interface contains SQL only; JDBI generates
 * the implementation. Each query declares its row mapper explicitly so the
 * mapping contract is visible at the call site.
 */
public interface UrlRepository {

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
    @RegisterRowMapper(UrlRowMapper.class)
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
}
