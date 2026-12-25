package com.urlshortener.repository;

import com.urlshortener.instrumentation.InstrumentationService;
import com.urlshortener.exception.IdempotencyConflictException;
import com.urlshortener.exception.RepositoryException;
import com.urlshortener.exception.ShortCodeCollisionException;
import com.urlshortener.model.UrlRecord;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.jdbi.v3.core.Jdbi;
import org.jdbi.v3.sqlobject.SqlObjectPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UrlRepositoryTest {

    private Jdbi jdbi;
    private UrlRepository persistence;

    @BeforeEach
    void setUp() {
        jdbi = Jdbi.create(
                "jdbc:h2:mem:persistence;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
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

        persistence = new UrlRepository(jdbi);
    }

    @Test
    void insertsFindsAndPings() {
        Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        Instant expiresAt = createdAt.plus(30, ChronoUnit.DAYS);

        persistence.insert("Good01", "https://example.com/ok", createdAt, expiresAt);

        Optional<UrlRecord> found = persistence.findActiveByShortCode("Good01");
        assertThat(found).isPresent();
        assertThat(found.get().shortCode()).isEqualTo("Good01");
        assertThat(found.get().actualUrl()).isEqualTo("https://example.com/ok");
        assertThat(persistence.ping()).isTrue();
    }

    @Test
    void translatesUniqueViolationsIntoCollisionExceptions() {
        Instant now = Instant.now();
        persistence.insert("Dup123", "https://example.com/one", now, now.plus(1, ChronoUnit.DAYS));

        assertThatThrownBy(() ->
                persistence.insert("Dup123", "https://example.com/two", now, now.plus(1, ChronoUnit.DAYS)))
                .isInstanceOfSatisfying(ShortCodeCollisionException.class, exception -> {
                    assertThat(exception.shortCode()).isEqualTo("Dup123");
                    assertThat(exception.getMessage()).contains("Dup123");
                });
    }

    @Test
    void deletesExpiredRowsAndReportsHowManyWereRemoved() {
        Instant now = Instant.now();
        persistence.insert("Old001", "https://example.com/old", now.minus(2, ChronoUnit.DAYS), now.minus(1, ChronoUnit.DAYS));
        persistence.insert("Live01", "https://example.com/live", now, now.plus(1, ChronoUnit.DAYS));

        assertThat(persistence.deleteExpired(10)).isEqualTo(1);
        assertThat(persistence.findActiveByShortCode("Old001")).isEmpty();
        assertThat(persistence.findActiveByShortCode("Live01")).isPresent();
    }

    @Test
    void wrapsInfrastructureFailuresForEveryOperation() {
        jdbi.useHandle(handle -> handle.execute("DROP TABLE urls"));

        Instant now = Instant.now();
        assertThatThrownBy(() -> persistence.insert("Fail01", "https://example.com", now, now.plus(1, ChronoUnit.DAYS)))
                .isInstanceOf(RepositoryException.class)
                .hasMessageContaining("insert");
        assertThatThrownBy(() -> persistence.findActiveByShortCode("Fail01"))
                .isInstanceOf(RepositoryException.class)
                .hasMessageContaining("find");
        assertThatThrownBy(() -> persistence.deleteExpired(10))
                .isInstanceOf(RepositoryException.class)
                .hasMessageContaining("delete");
    }

    @Test
    void pingReturnsFalseWhenNoConnectionCanBeObtained() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        com.zaxxer.hikari.HikariDataSource closedPool = new com.zaxxer.hikari.HikariDataSource();
        closedPool.setJdbcUrl("jdbc:h2:mem:persistence-down;DB_CLOSE_DELAY=-1");
        closedPool.setUsername("sa");
        closedPool.setPassword("");
        closedPool.setMaximumPoolSize(1);
        Jdbi downJdbi = Jdbi.create(closedPool).installPlugin(new SqlObjectPlugin());
        UrlRepository downPersistence = new UrlRepository(
                downJdbi,
                new InstrumentationService(registry)
        );
        closedPool.close();

        assertThat(downPersistence.ping()).isFalse();
        assertThat(failureCount(registry, "ping")).isEqualTo(1.0);
    }

    @Test
    void recordsDatabaseFailuresForEveryOperation() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        UrlRepository instrumented = new UrlRepository(jdbi, new InstrumentationService(registry));
        jdbi.useHandle(handle -> handle.execute("DROP TABLE urls"));

        Instant now = Instant.now();
        assertThatThrownBy(() -> instrumented.insert(
                "Fail02", "https://example.com", now, now.plus(1, ChronoUnit.DAYS)))
                .isInstanceOf(RepositoryException.class);
        assertThatThrownBy(() -> instrumented.findActiveByShortCode("Fail02"))
                .isInstanceOf(RepositoryException.class);
        assertThatThrownBy(() -> instrumented.deleteExpired(10))
                .isInstanceOf(RepositoryException.class);

        assertThat(failureCount(registry, "insert")).isEqualTo(1.0);
        assertThat(failureCount(registry, "find_active")).isEqualTo(1.0);
        assertThat(failureCount(registry, "delete_expired")).isEqualTo(1.0);

        // A collision is a database exception too, so it increments the same
        // operation counter before being translated.
        jdbi.useHandle(handle -> handle.execute("""
                CREATE TABLE urls (
                    id BIGSERIAL PRIMARY KEY,
                    short_code VARCHAR(64) NOT NULL UNIQUE,
                    actual_url VARCHAR(1024) NOT NULL,
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
                    expires_at TIMESTAMP WITH TIME ZONE NOT NULL
                )
                """));
        instrumented.insert("Dup002", "https://example.com/one", now, now.plus(1, ChronoUnit.DAYS));
        assertThatThrownBy(() -> instrumented.insert(
                "Dup002", "https://example.com/two", now, now.plus(1, ChronoUnit.DAYS)))
                .isInstanceOf(ShortCodeCollisionException.class);
        assertThat(failureCount(registry, "insert")).isEqualTo(2.0);
    }

    @Test
    void reservesIdempotencyKeysAndReturnsTheWinnerForReplays() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        Instant expiresAt = now.plus(1, ChronoUnit.DAYS);

        Optional<String> first = persistence.insertIdempotent(
                "admin", "key-1", "hash-a", "Idem01", "https://example.com/one", now, expiresAt);
        assertThat(first).isEmpty();
        assertThat(persistence.findActiveByShortCode("Idem01")).isPresent();

        Optional<String> replay = persistence.insertIdempotent(
                "admin", "key-1", "hash-a", "Idem02", "https://example.com/one", now, expiresAt);
        assertThat(replay).contains("Idem01");
        assertThat(persistence.findActiveByShortCode("Idem02")).isEmpty();

        assertThat(persistence.findIdempotency("admin", "key-1"))
                .hasValueSatisfying(record -> {
                    assertThat(record.shortCode()).isEqualTo("Idem01");
                    assertThat(record.requestHash()).isEqualTo("hash-a");
                });
    }

    @Test
    void rejectsIdempotencyKeyReuseForADifferentRequest() {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(1, ChronoUnit.DAYS);
        persistence.insertIdempotent(
                "admin", "key-2", "hash-a", "Idem03", "https://example.com/one", now, expiresAt);

        assertThatThrownBy(() -> persistence.insertIdempotent(
                "admin", "key-2", "hash-b", "Idem04", "https://example.com/two", now, expiresAt))
                .isInstanceOf(IdempotencyConflictException.class)
                .hasMessageContaining("Idempotency-Key reuse");

        assertThat(persistence.findActiveByShortCode("Idem04")).isEmpty();
    }

    @Test
    void translatesShortCodeCollisionsDuringIdempotentInsertsAndRollsBack() {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(1, ChronoUnit.DAYS);
        persistence.insert("Clash1", "https://example.com/existing", now, expiresAt);

        assertThatThrownBy(() -> persistence.insertIdempotent(
                "admin", "key-3", "hash-c", "Clash1", "https://example.com/new", now, expiresAt))
                .isInstanceOf(ShortCodeCollisionException.class);

        assertThat(persistence.findIdempotency("admin", "key-3")).isEmpty();
    }

    @Test
    void deletesExpiredIdempotencyKeysAndReportsHowManyWereRemoved() {
        Instant now = Instant.now();
        persistence.insertIdempotent(
                "admin", "old-key", "hash-old", "Old001", "https://example.com/old",
                now.minus(40, ChronoUnit.DAYS), now.minus(10, ChronoUnit.DAYS));
        persistence.insertIdempotent(
                "admin", "live-key", "hash-live", "Live01", "https://example.com/live",
                now, now.plus(1, ChronoUnit.DAYS));

        assertThat(persistence.deleteExpiredIdempotency(now.minus(30, ChronoUnit.DAYS))).isEqualTo(1);
        assertThat(persistence.findIdempotency("admin", "old-key")).isEmpty();
        assertThat(persistence.findIdempotency("admin", "live-key")).isPresent();
    }

    @Test
    void wrapsInfrastructureFailuresForIdempotencyOperations() {
        jdbi.useHandle(handle -> {
            handle.execute("DROP TABLE urls");
            handle.execute("DROP TABLE url_generation_idempotency");
        });
        Instant now = Instant.now();

        assertThatThrownBy(() -> persistence.findIdempotency("admin", "key-4"))
                .isInstanceOf(RepositoryException.class)
                .hasMessageContaining("idempotency");
        assertThatThrownBy(() -> persistence.insertIdempotent(
                "admin", "key-4", "hash-d", "Fail04", "https://example.com", now, now.plus(1, ChronoUnit.DAYS)))
                .isInstanceOf(RepositoryException.class)
                .hasMessageContaining("insert");
        assertThatThrownBy(() -> persistence.deleteExpiredIdempotency(now))
                .isInstanceOf(RepositoryException.class)
                .hasMessageContaining("expired idempotency keys");
    }

    private static double failureCount(SimpleMeterRegistry registry, String operation) {
        return registry.find("urlshortener.db.failures")
                .tag("operation", operation)
                .counters()
                .stream()
                .mapToDouble(Counter::count)
                .sum();
    }
}
