package com.urlshortener.service;

import com.urlshortener.config.AppConfig;
import com.urlshortener.metrics.InstrumentationService;
import com.urlshortener.repository.UrlPersistence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Periodically removes expired rows in bounded batches. Expiry is still
 * enforced on every read; this job only reclaims storage and keeps the table at
 * the one-month retention target.
 *
 * <p>Multiple API instances may run this job concurrently. Deletes are
 * idempotent, so duplicates are harmless; at larger scale replace it with a
 * single scheduled worker or a PostgreSQL advisory lock.</p>
 */
public final class ExpiredUrlCleanupJob implements AutoCloseable {

    private static final Logger LOGGER = LoggerFactory.getLogger(ExpiredUrlCleanupJob.class);
    private static final int MAX_BATCHES_PER_RUN = 100;

    private final UrlPersistence persistence;
    private final int batchSize;
    private final int urlTtlDays;
    private final InstrumentationService instrumentation;
    private final ScheduledExecutorService scheduler;

    public ExpiredUrlCleanupJob(UrlPersistence persistence, AppConfig config) {
        this(persistence, config, InstrumentationService.noop());
    }

    public ExpiredUrlCleanupJob(
            UrlPersistence persistence,
            AppConfig config,
            InstrumentationService instrumentation
    ) {
        this.persistence = persistence;
        this.batchSize = config.cleanupBatchSize();
        this.urlTtlDays = config.urlTtlDays();
        this.instrumentation = instrumentation;

        if (!config.cleanupEnabled()) {
            this.scheduler = null;
            LOGGER.info("Expired URL cleanup is disabled");
            return;
        }

        this.scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "expired-url-cleanup");
            thread.setDaemon(true);
            return thread;
        });
        this.scheduler.scheduleWithFixedDelay(
                this::runCleanupNow,
                1,
                config.cleanupIntervalMinutes(),
                TimeUnit.MINUTES
        );
        LOGGER.info("Expired URL cleanup scheduled every {} minutes", config.cleanupIntervalMinutes());
    }

    /**
     * Runs one bounded cleanup pass. Package-private so tests can exercise the
     * batching logic without waiting for the scheduler interval.
     */
    void runCleanupNow() {
        try {
            int totalDeleted = 0;
            int batches = 0;
            int deleted;
            do {
                deleted = persistence.deleteExpired(batchSize);
                totalDeleted += deleted;
                batches++;
            } while (deleted == batchSize && batches < MAX_BATCHES_PER_RUN);

            if (totalDeleted > 0) {
                LOGGER.info("Cleanup deleted {} expired urls in {} batch(es)", totalDeleted, batches);
            }

            // Idempotency keys are only useful while their URL is alive; after
            // the retention window a replay would return a dead short code.
            Instant cutoff = Instant.now().minus(urlTtlDays, ChronoUnit.DAYS);
            int deletedIdempotency = persistence.deleteExpiredIdempotency(cutoff);
            if (deletedIdempotency > 0) {
                LOGGER.info("Cleanup deleted {} expired idempotency keys", deletedIdempotency);
            }

            instrumentation.cleanupRun(totalDeleted, false);
        } catch (RuntimeException exception) {
            LOGGER.error("Expired URL cleanup failed", exception);
            instrumentation.cleanupRun(0, true);
        }
    }

    @Override
    public void close() {
        if (scheduler != null) {
            scheduler.shutdownNow();
        }
    }
}
