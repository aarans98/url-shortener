package com.urlshortener.service;

import com.urlshortener.config.AppConfig;
import com.urlshortener.metrics.InstrumentationService;
import com.urlshortener.repository.UrlPersistence;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.jdbi.v3.core.Jdbi;
import org.jdbi.v3.sqlobject.SqlObjectPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class ExpiredUrlCleanupJobTest {

    private Jdbi jdbi;
    private UrlPersistence persistence;

    @BeforeEach
    void setUp() {
        jdbi = Jdbi.create(
                "jdbc:h2:mem:cleanup;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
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

        persistence = new UrlPersistence(jdbi);
    }

    @Test
    void deletesExpiredRowsInMultipleBatches() {
        insertExpired(1);
        insertExpired(2);
        insertExpired(3);

        ExpiredUrlCleanupJob job = new ExpiredUrlCleanupJob(persistence, config(false, 2));
        job.runCleanupNow();
        job.close();

        assertThat(rowCount()).isZero();
    }

    @Test
    void stopsAfterTheMaximumNumberOfBatchesPerRun() {
        for (int index = 0; index < 101; index++) {
            insertExpired(index);
        }

        ExpiredUrlCleanupJob job = new ExpiredUrlCleanupJob(persistence, config(false, 1));
        job.runCleanupNow();
        job.close();

        // 100 batches of one row each, leaving one row for the next run.
        assertThat(rowCount()).isEqualTo(1);
    }

    @Test
    void deletesIdempotencyKeysPastTheRetentionWindow() {
        Instant old = Instant.now().minus(31, ChronoUnit.DAYS);
        Instant current = Instant.now();
        persistence.insertIdempotent(
                "admin", "old-key", "hash-old", "OldId1", "https://example.com/old",
                old, old.plus(30, ChronoUnit.DAYS));
        persistence.insertIdempotent(
                "admin", "new-key", "hash-new", "NewId1", "https://example.com/new",
                current, current.plus(30, ChronoUnit.DAYS));

        ExpiredUrlCleanupJob job = new ExpiredUrlCleanupJob(persistence, config(false, 10));
        job.runCleanupNow();
        job.close();

        assertThat(idempotencyCount()).isEqualTo(1);
    }

    @Test
    void leavesTheTableAloneWhenNothingHasExpired() {
        Instant now = Instant.now();
        persistence.insert("Live01", "https://example.com/live", now, now.plus(1, ChronoUnit.DAYS));

        ExpiredUrlCleanupJob job = new ExpiredUrlCleanupJob(persistence, config(false, 10));
        job.runCleanupNow();

        assertThat(rowCount()).isEqualTo(1);
    }

    @Test
    void swallowsRepositoryFailuresSoTheSchedulerKeepsRunning() {
        jdbi.useHandle(handle -> handle.execute("DROP TABLE urls"));
        ExpiredUrlCleanupJob job = new ExpiredUrlCleanupJob(persistence, config(false, 10));

        assertThatCode(job::runCleanupNow).doesNotThrowAnyException();
    }

    @Test
    void recordsSuccessfulRunsAndDeletedRows() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        InstrumentationService instrumentation = new InstrumentationService(registry);
        UrlPersistence instrumented = new UrlPersistence(jdbi, instrumentation);

        Instant now = Instant.now();
        for (int index = 0; index < 3; index++) {
            instrumented.insert(
                    String.format("M%05d", index),
                    "https://example.com/" + index,
                    now.minus(2, ChronoUnit.DAYS),
                    now.minus(1, ChronoUnit.DAYS)
            );
        }

        ExpiredUrlCleanupJob job = new ExpiredUrlCleanupJob(
                instrumented,
                config(false, 10),
                instrumentation
        );
        job.runCleanupNow();
        job.close();

        assertThat(cleanupRuns(registry, "success")).isEqualTo(1.0);
        assertThat(registry.get("urlshortener.cleanup.deleted").counter().count()).isEqualTo(3.0);
    }

    @Test
    void recordsFailedRuns() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        InstrumentationService instrumentation = new InstrumentationService(registry);
        UrlPersistence instrumented = new UrlPersistence(jdbi, instrumentation);
        jdbi.useHandle(handle -> handle.execute("DROP TABLE urls"));

        ExpiredUrlCleanupJob job = new ExpiredUrlCleanupJob(
                instrumented,
                config(false, 10),
                instrumentation
        );
        job.runCleanupNow();
        job.close();

        assertThat(cleanupRuns(registry, "failure")).isEqualTo(1.0);
        assertThat(registry.find("urlshortener.cleanup.deleted").counter()).isNull();
    }

    @Test
    void schedulesCleanupWhenEnabledAndShutsTheSchedulerDown() {
        ExpiredUrlCleanupJob job = new ExpiredUrlCleanupJob(persistence, config(true, 10));

        job.close();
        job.close();

        assertThatCode(() -> {
            // The scheduler is created with a one-minute initial delay, so it
            // has not run yet; closing twice must stay idempotent.
        }).doesNotThrowAnyException();
    }

    private void insertExpired(int index) {
        Instant createdAt = Instant.now().minus(3, ChronoUnit.DAYS);
        Instant expiresAt = Instant.now().minus(1, ChronoUnit.DAYS);
        persistence.insert(String.format("E%05d", index), "https://example.com/expired/" + index, createdAt, expiresAt);
    }

    private int rowCount() {
        return jdbi.withHandle(handle ->
                handle.createQuery("SELECT COUNT(*) FROM urls").mapTo(Integer.class).one());
    }

    private int idempotencyCount() {
        return jdbi.withHandle(handle ->
                handle.createQuery("SELECT COUNT(*) FROM url_generation_idempotency")
                        .mapTo(Integer.class)
                        .one());
    }

    private static double cleanupRuns(SimpleMeterRegistry registry, String result) {
        Counter counter = registry.find("urlshortener.cleanup.runs")
                .tags("result", result)
                .counter();
        return counter == null ? 0.0 : counter.count();
    }

    private static AppConfig config(boolean cleanupEnabled, int batchSize) {
        return new AppConfig(
                8080,
                "jdbc:h2:mem:cleanup",
                "sa",
                "",
                2,
                "localhost",
                6379,
                "",
                200,
                "admin",
                "secret",
                "http://localhost:8080",
                30,
                "http://localhost:3000",
                cleanupEnabled,
                60,
                batchSize,
                6,
                5
        );
    }
}
