package com.urlshortener.repository;

import com.urlshortener.model.UrlRecord;
import org.jdbi.v3.core.Jdbi;
import org.jdbi.v3.sqlobject.SqlObjectPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Exercises the SqlObject SQL and java.time bindings against H2 in PostgreSQL
 * compatibility mode. The production migration is still PostgreSQL-specific.
 */
class UrlDBInterfaceTest {

    private UrlDBInterface repository;

    @BeforeEach
    void setUp() {
        Jdbi jdbi = Jdbi.create(
                "jdbc:h2:mem:urls;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
                "sa",
                ""
        ).installPlugin(new SqlObjectPlugin());

        jdbi.useHandle(handle -> {
            handle.execute("DROP TABLE IF EXISTS url_generation_idempotency");
            handle.execute("DROP TABLE IF EXISTS urls");
            handle.execute("""
                    CREATE TABLE urls (
                        id BIGSERIAL PRIMARY KEY,
                        short_code VARCHAR(64) NOT NULL UNIQUE,
                        actual_url VARCHAR(1024) NOT NULL,
                        created_at TIMESTAMP WITH TIME ZONE NOT NULL,
                        expires_at TIMESTAMP WITH TIME ZONE NOT NULL
                    )
                    """);
            handle.execute("""
                    CREATE TABLE url_generation_idempotency (
                        principal VARCHAR(128) NOT NULL,
                        idempotency_key VARCHAR(128) NOT NULL,
                        request_hash VARCHAR(64) NOT NULL,
                        short_code VARCHAR(64) NOT NULL,
                        created_at TIMESTAMP WITH TIME ZONE NOT NULL,
                        CONSTRAINT pk_url_generation_idempotency PRIMARY KEY (principal, idempotency_key)
                    )
                    """);
        });

        repository = jdbi.onDemand(UrlDBInterface.class);
    }

    @Test
    void insertsAndFindsAnActiveUrl() {
        Instant createdAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant expiresAt = createdAt.plus(30, ChronoUnit.DAYS);

        repository.insert("Ab12Cd", "https://example.com/a/long/path", createdAt, expiresAt);

        Optional<UrlRecord> found = repository.findActiveByShortCode("Ab12Cd");
        assertThat(found).isPresent();
        assertThat(found.get().actualUrl()).isEqualTo("https://example.com/a/long/path");
        assertThat(found.get().createdAt()).isEqualTo(createdAt);
        assertThat(found.get().expiresAt()).isEqualTo(expiresAt);
    }

    @Test
    void doesNotReturnExpiredUrls() {
        Instant createdAt = Instant.now().minus(2, ChronoUnit.DAYS);
        Instant expiresAt = Instant.now().minus(1, ChronoUnit.DAYS);

        repository.insert("Ex12Pq", "https://example.com/expired", createdAt, expiresAt);

        assertThat(repository.findActiveByShortCode("Ex12Pq")).isEmpty();
    }

    @Test
    void deletesExpiredRowsInBatches() {
        Instant now = Instant.now();
        repository.insert("Ol12De", "https://example.com/old", now.minus(3, ChronoUnit.DAYS), now.minus(1, ChronoUnit.DAYS));
        repository.insert("Ne12Wr", "https://example.com/new", now, now.plus(30, ChronoUnit.DAYS));

        assertThat(repository.deleteExpired(10)).isEqualTo(1);
        assertThat(repository.findActiveByShortCode("Ol12De")).isEmpty();
        assertThat(repository.findActiveByShortCode("Ne12Wr")).isPresent();
    }
}
