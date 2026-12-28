package com.urlshortener.analytics.worker.storage;

import com.urlshortener.analytics.db.AnalyticsDataSourceFactory;
import com.urlshortener.analytics.db.AnalyticsDatabase;
import com.urlshortener.analytics.db.AnalyticsDbConfig;
import com.urlshortener.analytics.worker.instrumentation.InstrumentationService;
import com.urlshortener.analytics.worker.testdata.TimescaleDatabase;
import com.zaxxer.hikari.HikariDataSource;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
class RawStoreMonitorTest {

    private static final int RETENTION_DAYS = 90;
    private static final String INSERT_EVENT_SQL = """
            INSERT INTO analytics_events (event_date, event_id, schema_version, event_type, occurred_at, short_code)
            VALUES (?, ?, 1, 'link_redirected', ?, 'abc123')
            """;

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = TimescaleDatabase.newContainer();

    private static HikariDataSource dataSource;

    private SimpleMeterRegistry registry;
    private RawStoreMonitor monitor;

    @BeforeAll
    static void migrateAndOpenPool() {
        AnalyticsDbConfig config = new AnalyticsDbConfig(TimescaleDatabase.jdbcUrl(POSTGRES), RETENTION_DAYS);
        new AnalyticsDatabase(config).bootstrap();
        dataSource = AnalyticsDataSourceFactory.create(config);
    }

    @AfterAll
    static void closePool() {
        dataSource.close();
    }

    @BeforeEach
    void createMonitor() {
        registry = new SimpleMeterRegistry();
        monitor = new RawStoreMonitor(dataSource, RETENTION_DAYS, new InstrumentationService(registry),
                Executors.newSingleThreadScheduledExecutor());
    }

    @AfterEach
    void closeMonitor() {
        monitor.close();
    }

    @Test
    void reportsChunkCountAndBytesFromRawRows() throws SQLException {
        insertEvent(LocalDate.of(2026, 12, 1));
        insertEvent(LocalDate.of(2026, 12, 2));

        monitor.sample();

        assertThat(gauge("analytics.raw.chunks")).isEqualTo(2.0);
        assertThat(gauge("analytics.raw.bytes")).isPositive();
    }

    @Test
    void reportsRetentionDaysAndNoFailuresOnFreshPolicy() {
        monitor.sample();

        assertThat(gauge("analytics.raw.retention_days")).isEqualTo(RETENTION_DAYS);
        assertThat(gauge("analytics.retention.failures")).isZero();
    }

    private double gauge(String name) {
        return registry.get(name).gauge().value();
    }

    private static void insertEvent(LocalDate date) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement insert = connection.prepareStatement(INSERT_EVENT_SQL)) {
            insert.setObject(1, date);
            insert.setObject(2, UUID.randomUUID());
            insert.setObject(3, date.atStartOfDay().atOffset(ZoneOffset.UTC));
            insert.executeUpdate();
        }
    }
}
