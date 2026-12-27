package com.urlshortener.analytics.worker.derive;

import com.urlshortener.analytics.db.AnalyticsDataSourceFactory;
import com.urlshortener.analytics.worker.instrumentation.InstrumentationService;
import org.jdbi.v3.core.Handle;
import org.jdbi.v3.core.Jdbi;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.time.Clock;
import java.time.LocalDate;

public final class DeriveJob {

    public enum Outcome { SKIPPED, SUCCEEDED, FAILED }

    static final long LOCK_KEY = 4_100_231_992_001L;

    private static final Logger LOGGER = LoggerFactory.getLogger(DeriveJob.class);

    private final Jdbi jdbi;
    private final InstrumentationService instrumentation;
    private final Clock clock;
    private final int lookbackDays;

    public DeriveJob(DataSource dataSource, InstrumentationService instrumentation, Clock clock, int lookbackDays) {
        this.jdbi = AnalyticsDataSourceFactory.createJdbi(dataSource);
        this.instrumentation = instrumentation;
        this.clock = clock;
        this.lookbackDays = lookbackDays;
    }

    public Outcome run() {
        try {
            return jdbi.withHandle(this::runLocked);
        } catch (RuntimeException exception) {
            LOGGER.error("derive run failed", exception);
            instrumentation.deriveFailed();
            return Outcome.FAILED;
        }
    }

    private Outcome runLocked(Handle handle) {
        DeriveDBInterface dao = handle.attach(DeriveDBInterface.class);
        if (!dao.tryLock(LOCK_KEY)) {
            LOGGER.info("derive skipped: lock held by another instance");
            return Outcome.SKIPPED;
        }
        try {
            return rebuildLookback(handle);
        } finally {
            dao.unlock(LOCK_KEY);
        }
    }

    private Outcome rebuildLookback(Handle handle) {
        LocalDate today = LocalDate.now(clock);
        boolean complete = true;
        for (int daysAgo = 1; daysAgo <= lookbackDays; daysAgo++) {
            if (!rebuildDate(handle, today.minusDays(daysAgo))) {
                complete = false;
            }
        }
        if (!complete) {
            return Outcome.FAILED;
        }
        instrumentation.deriveSucceeded(clock.instant());
        return Outcome.SUCCEEDED;
    }

    private boolean rebuildDate(Handle handle, LocalDate statDate) {
        try {
            handle.useTransaction(transaction -> {
                DeriveDBInterface dao = transaction.attach(DeriveDBInterface.class);
                dao.deleteLinkStats(statDate);
                dao.deleteDimStats(statDate);
                dao.deleteBusinessStats(statDate);
                dao.insertLinkStats(statDate);
                dao.insertDimStats(statDate);
                dao.insertBusinessStats(statDate);
            });
            return true;
        } catch (RuntimeException exception) {
            LOGGER.error("derive failed for {}; retried on next run", statDate, exception);
            instrumentation.deriveFailed();
            return false;
        }
    }
}
