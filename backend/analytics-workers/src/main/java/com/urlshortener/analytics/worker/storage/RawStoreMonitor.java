package com.urlshortener.analytics.worker.storage;

import com.urlshortener.analytics.worker.instrumentation.InstrumentationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public final class RawStoreMonitor implements AutoCloseable {

    private static final Logger LOGGER = LoggerFactory.getLogger(RawStoreMonitor.class);
    private static final long SAMPLE_INTERVAL_SECONDS = 60;
    private static final String CHUNKS_SQL =
            "SELECT count(*) FROM timescaledb_information.chunks WHERE hypertable_name = 'analytics_events'";
    private static final String BYTES_SQL =
            "SELECT total_bytes FROM hypertable_detailed_size('analytics_events')";
    private static final String RETENTION_FAILURES_SQL = """
            SELECT COALESCE(SUM(stats.total_failures), 0)
            FROM timescaledb_information.job_stats stats
            JOIN timescaledb_information.jobs jobs USING (job_id)
            WHERE jobs.proc_name = 'policy_retention' AND jobs.hypertable_name = 'analytics_events'
            """;

    private final DataSource dataSource;
    private final int retentionDays;
    private final InstrumentationService instrumentation;
    private final ScheduledExecutorService executor;

    public RawStoreMonitor(DataSource dataSource, int retentionDays, InstrumentationService instrumentation,
                           ScheduledExecutorService executor) {
        this.dataSource = dataSource;
        this.retentionDays = retentionDays;
        this.instrumentation = instrumentation;
        this.executor = executor;
    }

    public void start() {
        executor.scheduleAtFixedRate(this::sample, 0, SAMPLE_INTERVAL_SECONDS, TimeUnit.SECONDS);
    }

    public void sample() {
        try (Connection connection = dataSource.getConnection()) {
            instrumentation.rawStoreSampled(
                    longValue(connection, CHUNKS_SQL),
                    longValue(connection, BYTES_SQL),
                    longValue(connection, RETENTION_FAILURES_SQL),
                    retentionDays);
        } catch (SQLException | RuntimeException exception) {
            LOGGER.warn("Raw store sample failed", exception);
        }
    }

    @Override
    public void close() {
        executor.shutdownNow();
    }

    private static long longValue(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(sql)) {
            rows.next();
            return rows.getLong(1);
        }
    }
}
