package com.urlshortener.analytics.worker.derive;

import com.urlshortener.analytics.db.AnalyticsDataSourceFactory;
import com.urlshortener.analytics.db.AnalyticsDatabase;
import com.urlshortener.analytics.db.AnalyticsDbConfig;
import com.urlshortener.analytics.worker.instrumentation.InstrumentationService;
import com.urlshortener.analytics.worker.testdata.TimescaleDatabase;
import com.zaxxer.hikari.HikariDataSource;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.urlshortener.analytics.worker.derive.DeriveJob.Outcome.FAILED;
import static com.urlshortener.analytics.worker.derive.DeriveJob.Outcome.SKIPPED;
import static com.urlshortener.analytics.worker.derive.DeriveJob.Outcome.SUCCEEDED;
import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
class DeriveJobIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-28T00:30:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final LocalDate D_1 = LocalDate.of(2026, 12, 27);
    private static final LocalDate D_2 = LocalDate.of(2026, 12, 26);
    private static final String INSERT_EVENT_SQL = """
            INSERT INTO analytics_events (event_date, event_id, schema_version, event_type, occurred_at, short_code,
                                          visitor_hash, device_type, os_type, browser)
            VALUES (?, ?, 1, ?, ?, ?, ?, ?, ?, ?)
            """;

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = TimescaleDatabase.newContainer();

    private static HikariDataSource dataSource;

    private SimpleMeterRegistry registry;
    private DeriveJob job;

    @BeforeAll
    static void migrateAndOpenPool() {
        AnalyticsDbConfig config = new AnalyticsDbConfig(TimescaleDatabase.jdbcUrl(POSTGRES), 90);
        new AnalyticsDatabase(config).migrate();
        dataSource = AnalyticsDataSourceFactory.create(config);
    }

    @AfterAll
    static void closePool() {
        dataSource.close();
    }

    @BeforeEach
    void resetTablesAndJob() throws SQLException {
        execute("TRUNCATE analytics_events, analytics_links, daily_link_stats, daily_dim_stats, daily_business_stats");
        registry = new SimpleMeterRegistry();
        job = new DeriveJob(dataSource, new InstrumentationService(registry), CLOCK, 2);
    }

    @Test
    void rerunOnSameDateGivesIdenticalRows() throws SQLException {
        insertRedirect(D_1, "aB3xY", "v1", "mobile", "android", "chrome");
        insertRedirect(D_1, "aB3xY", "v2", "desktop", "windows", "firefox");
        insertEvent(D_1, "link_not_found", "zZ9yY", null, null, null, null);
        assertThat(job.run()).isEqualTo(SUCCEEDED);
        List<String> firstLinks = rows("daily_link_stats");
        List<String> firstDims = rows("daily_dim_stats");
        List<String> firstBusiness = rows("daily_business_stats");

        assertThat(job.run()).isEqualTo(SUCCEEDED);
        assertThat(rows("daily_link_stats")).isEqualTo(firstLinks);
        assertThat(rows("daily_dim_stats")).isEqualTo(firstDims);
        assertThat(rows("daily_business_stats")).isEqualTo(firstBusiness);

        execute("DELETE FROM daily_link_stats WHERE stat_date = DATE '2026-12-27'");
        execute("DELETE FROM daily_dim_stats WHERE stat_date = DATE '2026-12-27'");
        execute("DELETE FROM daily_business_stats WHERE stat_date = DATE '2026-12-27'");
        assertThat(job.run()).isEqualTo(SUCCEEDED);
        assertThat(rows("daily_link_stats")).isEqualTo(firstLinks);
        assertThat(rows("daily_dim_stats")).isEqualTo(firstDims);
        assertThat(rows("daily_business_stats")).isEqualTo(firstBusiness);
    }

    @Test
    void aggregatesMatchRawRowsForEachDimension() throws SQLException {
        insertRedirect(D_1, "aB3xY", "v1", "mobile", "android", "chrome");
        insertRedirect(D_1, "aB3xY", "v1", "mobile", "android", "chrome");
        insertRedirect(D_1, "aB3xY", "v2", "desktop", "windows", "firefox");
        insertEvent(D_1, "link_created", "aB3xY", null, null, null, null);
        insertEvent(D_1, "link_not_found", "zZ9yY", null, null, null, null);

        assertThat(job.run()).isEqualTo(SUCCEEDED);

        assertThat(scalar("SELECT clicks FROM daily_link_stats WHERE short_code = 'aB3xY'")).isEqualTo(3L);
        assertThat(scalar("SELECT unique_visitors FROM daily_link_stats WHERE short_code = 'aB3xY'")).isEqualTo(2L);
        assertThat(scalar("SELECT clicks FROM daily_dim_stats WHERE dim = 'device_type' AND value = 'mobile'"))
                .isEqualTo(2L);
        assertThat(scalar("SELECT clicks FROM daily_dim_stats WHERE dim = 'os_type' AND value = 'windows'"))
                .isEqualTo(1L);
        assertThat(scalar("SELECT clicks FROM daily_dim_stats WHERE dim = 'browser' AND value = 'chrome'"))
                .isEqualTo(2L);
        assertThat(scalar("SELECT redirects FROM daily_business_stats WHERE stat_date = DATE '2026-12-27'"))
                .isEqualTo(3L);
        assertThat(scalar("SELECT not_found_hits FROM daily_business_stats WHERE stat_date = DATE '2026-12-27'"))
                .isEqualTo(1L);
        assertThat(scalar("SELECT links_created FROM daily_business_stats WHERE stat_date = DATE '2026-12-27'"))
                .isEqualTo(1L);
    }

    @Test
    void lockHeldByAnotherInstanceSkipsAndWritesNothing() throws SQLException {
        insertRedirect(D_1, "aB3xY", "v1", "mobile", "android", "chrome");
        try (Connection otherInstance = dataSource.getConnection()) {
            callLockFunction(otherInstance, "pg_advisory_lock");

            try {
                assertThat(job.run()).isEqualTo(SKIPPED);
                assertThat(rows("daily_link_stats")).isEmpty();
                assertThat(registry.get("analytics.derive.last_success_timestamp").gauge().value()).isZero();
            } finally {
                callLockFunction(otherInstance, "pg_advisory_unlock");
            }
        }

        assertThat(job.run()).isEqualTo(SUCCEEDED);
        assertThat(rows("daily_link_stats")).hasSize(1);
    }

    @Test
    void lateEventForDMinusTwoIsCountedOnNextRun() throws SQLException {
        insertRedirect(D_1, "aB3xY", "v1", "mobile", "android", "chrome");
        assertThat(job.run()).isEqualTo(SUCCEEDED);
        assertThat(rowsFor("daily_link_stats", D_2)).isEmpty();

        insertRedirect(D_2, "aB3xY", "v9", "desktop", "linux", "firefox");
        assertThat(job.run()).isEqualTo(SUCCEEDED);

        assertThat(scalar("SELECT clicks FROM daily_link_stats WHERE stat_date = DATE '2026-12-26'")).isEqualTo(1L);
    }

    @Test
    void emptyDateWritesZeroRowsWithoutErrorAndSetsLastSuccess() throws SQLException {
        assertThat(job.run()).isEqualTo(SUCCEEDED);

        assertThat(rows("daily_link_stats")).isEmpty();
        assertThat(rows("daily_dim_stats")).isEmpty();
        assertThat(rows("daily_business_stats")).isEmpty();
        assertThat(registry.get("analytics.derive.last_success_timestamp").gauge().value())
                .isEqualTo(NOW.getEpochSecond());
        assertThat(registry.counter("analytics.derive.failures").count()).isZero();
    }

    @Test
    void visitorOnTwoDaysIsUniqueOncePerDayAndNeverSummed() throws SQLException {
        insertRedirect(D_2, "aB3xY", "v1", "mobile", "android", "chrome");
        insertRedirect(D_1, "aB3xY", "v1", "mobile", "android", "chrome");
        insertRedirect(D_1, "aB3xY", "v1", "mobile", "android", "chrome");
        insertRedirect(D_1, "aB3xY", "v2", "mobile", "android", "chrome");

        assertThat(job.run()).isEqualTo(SUCCEEDED);

        assertThat(scalar("SELECT unique_visitors FROM daily_link_stats WHERE stat_date = DATE '2026-12-26'"))
                .isEqualTo(1L);
        assertThat(scalar("SELECT unique_visitors FROM daily_link_stats WHERE stat_date = DATE '2026-12-27'"))
                .isEqualTo(2L);
    }

    @Test
    void failedDateRollsBackAndKeepsPreviousAggregates() throws SQLException {
        insertRedirect(D_1, "aB3xY", "v1", "mobile", "android", "chrome");
        assertThat(job.run()).isEqualTo(SUCCEEDED);
        long lastSuccess = NOW.getEpochSecond();
        insertRedirect(D_1, "aB3xY", "v2", "desktop", "windows", "firefox");
        installDimInsertFailure();

        try {
            assertThat(job.run()).isEqualTo(FAILED);
        } finally {
            removeDimInsertFailure();
        }

        assertThat(registry.counter("analytics.derive.failures").count()).isEqualTo(1.0);
        assertThat(scalar("SELECT clicks FROM daily_link_stats WHERE stat_date = DATE '2026-12-27'")).isEqualTo(1L);
        assertThat(registry.get("analytics.derive.last_success_timestamp").gauge().value())
                .isEqualTo((double) lastSuccess);
    }

    @Test
    void databaseOutageReturnsFailedAndCountsFailure() {
        HikariDataSource closed = AnalyticsDataSourceFactory.create(
                new AnalyticsDbConfig(TimescaleDatabase.jdbcUrl(POSTGRES), 90));
        closed.close();
        DeriveJob outage = new DeriveJob(closed, new InstrumentationService(registry), CLOCK, 2);

        assertThat(outage.run()).isEqualTo(FAILED);
        assertThat(registry.counter("analytics.derive.failures").count()).isEqualTo(1.0);
    }

    private static void insertRedirect(LocalDate date, String shortCode, String visitorHash,
                                       String device, String os, String browser) throws SQLException {
        insertEvent(date, "link_redirected", shortCode, visitorHash, device, os, browser);
    }

    private static void insertEvent(LocalDate date, String eventType, String shortCode, String visitorHash,
                                    String device, String os, String browser) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement insert = connection.prepareStatement(INSERT_EVENT_SQL)) {
            insert.setObject(1, date);
            insert.setObject(2, UUID.randomUUID());
            insert.setString(3, eventType);
            insert.setObject(4, date.atTime(12, 0).atOffset(ZoneOffset.UTC));
            insert.setString(5, shortCode);
            insert.setString(6, visitorHash);
            insert.setString(7, device);
            insert.setString(8, os);
            insert.setString(9, browser);
            insert.executeUpdate();
        }
    }

    private static void installDimInsertFailure() throws SQLException {
        execute("""
                CREATE OR REPLACE FUNCTION fail_dim_insert() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN RAISE EXCEPTION 'forced dim failure'; END $$
                """);
        execute("CREATE TRIGGER fail_dims BEFORE INSERT ON daily_dim_stats "
                + "FOR EACH ROW EXECUTE FUNCTION fail_dim_insert()");
    }

    private static void removeDimInsertFailure() throws SQLException {
        execute("DROP TRIGGER IF EXISTS fail_dims ON daily_dim_stats");
        execute("DROP FUNCTION IF EXISTS fail_dim_insert()");
    }

    private static void callLockFunction(Connection connection, String function) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT " + function + "(?)")) {
            statement.setLong(1, DeriveJob.LOCK_KEY);
            statement.execute();
        }
    }

    private static List<String> rows(String table) throws SQLException {
        return query("SELECT row_to_json(t)::text FROM (SELECT * FROM " + table + " ORDER BY 1, 2) t");
    }

    private static List<String> rowsFor(String table, LocalDate date) throws SQLException {
        return query("SELECT row_to_json(t)::text FROM (SELECT * FROM " + table
                + " WHERE stat_date = DATE '" + date + "') t");
    }

    private static List<String> query(String sql) throws SQLException {
        List<String> rows = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            while (result.next()) {
                rows.add(result.getString(1));
            }
        }
        return rows;
    }

    private static void execute(String sql) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.execute();
        }
    }

    private static Object scalar(String sql) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(sql)) {
            rows.next();
            return rows.getObject(1);
        }
    }
}
