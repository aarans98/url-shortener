package com.urlshortener.analytics.db;

import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.containers.wait.strategy.WaitAllStrategy;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers
class AnalyticsDatabaseTest {

    private static final DockerImageName TIMESCALE_IMAGE =
            DockerImageName.parse("timescale/timescaledb:2.17.2-pg16").asCompatibleSubstituteFor("postgres");
    private static final int EXPECTED_MIGRATIONS = 6;
    private static final List<String> ANALYTICS_TABLES = List.of(
            "analytics_events", "analytics_links", "daily_link_stats", "daily_dim_stats", "daily_business_stats");
    private static final String INSERT_EVENT_SQL = """
            INSERT INTO analytics_events (event_date, event_id, schema_version, event_type, occurred_at, short_code)
            VALUES (?, ?, 1, ?, ?, 'abc123')
            ON CONFLICT (event_date, event_id) DO NOTHING
            """;
    private static final String RETENTION_JOB_ID_SQL = """
            SELECT job_id FROM timescaledb_information.jobs
            WHERE proc_name = 'policy_retention' AND hypertable_name = 'analytics_events'
            """;

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(TIMESCALE_IMAGE)
            .waitingFor(new WaitAllStrategy()
                    .withStrategy(Wait.forSuccessfulCommand("pg_isready -h 127.0.0.1"))
                    .withStrategy(Wait.forListeningPort())
                    .withStartupTimeout(Duration.ofSeconds(120)));

    @Test
    void migrationCreatesAllAnalyticsTablesOnEmptyDatabase() throws SQLException {
        String url = freshDatabaseUrl();

        assertThat(new AnalyticsDatabase(config(url, 90)).migrate()).isEqualTo(EXPECTED_MIGRATIONS);

        for (String table : ANALYTICS_TABLES) {
            assertThat(scalar(url, "SELECT count(*) FROM information_schema.tables WHERE table_name = '" + table + "'"))
                    .as(table)
                    .isEqualTo(1L);
        }
    }

    @Test
    void secondMigrationRunIsNoOp() throws SQLException {
        String url = freshDatabaseUrl();
        AnalyticsDatabase database = new AnalyticsDatabase(config(url, 90));

        database.migrate();

        assertThat(database.migrate()).isZero();
    }

    @Test
    void analyticsEventsIsHypertableWithOneDayChunksOnEventDate() throws SQLException {
        String url = freshDatabaseUrl();
        new AnalyticsDatabase(config(url, 90)).migrate();

        assertThat(scalar(url, "SELECT count(*) FROM timescaledb_information.hypertables "
                + "WHERE hypertable_name = 'analytics_events'")).isEqualTo(1L);
        assertThat(scalar(url, "SELECT time_interval = INTERVAL '1 day' FROM timescaledb_information.dimensions "
                + "WHERE hypertable_name = 'analytics_events' AND column_name = 'event_date'")).isEqualTo(true);
    }

    @Test
    void duplicateEventIdForSameDateIsStoredOnce() throws SQLException {
        String url = freshDatabaseUrl();
        new AnalyticsDatabase(config(url, 90)).migrate();
        LocalDate date = LocalDate.of(2026, 12, 1);
        UUID eventId = UUID.randomUUID();

        assertThat(insertEvent(url, date, eventId, "link_created")).isEqualTo(1);
        assertThat(insertEvent(url, date, eventId, "link_created")).isZero();

        assertThat(scalar(url, "SELECT count(*) FROM analytics_events")).isEqualTo(1L);
    }

    @Test
    void rowForNewDateCreatesItsOwnChunkAndIsStored() throws SQLException {
        String url = freshDatabaseUrl();
        new AnalyticsDatabase(config(url, 90)).migrate();
        long chunksBefore = (long) scalar(url, "SELECT count(*) FROM show_chunks('analytics_events')");

        insertEvent(url, LocalDate.of(2020, 1, 15), UUID.randomUUID(), "link_redirected");

        assertThat(scalar(url, "SELECT count(*) FROM show_chunks('analytics_events')"))
                .isEqualTo(chunksBefore + 1);
        assertThat(scalar(url, "SELECT count(*) FROM analytics_events WHERE event_date = DATE '2020-01-15'"))
                .isEqualTo(1L);
    }

    @Test
    void unknownEventTypeIsRejected() throws SQLException {
        String url = freshDatabaseUrl();
        new AnalyticsDatabase(config(url, 90)).migrate();

        assertThatThrownBy(() -> insertEvent(url, LocalDate.of(2026, 12, 1), UUID.randomUUID(), "link_bogus"))
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("chk_analytics_events_type");
    }

    @Test
    void bootstrapMigratesAndAppliesRawRetentionPolicy() throws SQLException {
        String url = freshDatabaseUrl();

        new AnalyticsDatabase(config(url, 90)).bootstrap();

        assertThat(scalar(url, "SELECT count(*) FROM timescaledb_information.hypertables "
                + "WHERE hypertable_name = 'analytics_events'")).isEqualTo(1L);
        assertThat(retentionDropAfter(url)).isEqualTo("90 days");
    }

    @Test
    void retentionJobDropsChunksOlderThanRetentionAndKeepsNewer() throws SQLException {
        String url = freshDatabaseUrl();
        new AnalyticsDatabase(config(url, 90)).bootstrap();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate old = today.minusDays(100);
        LocalDate recent = today.minusDays(1);
        insertEvent(url, old, UUID.randomUUID(), "link_created");
        insertEvent(url, recent, UUID.randomUUID(), "link_created");

        runRetentionJob(url);

        assertThat(rowsOn(url, old)).isZero();
        assertThat(rowsOn(url, recent)).isEqualTo(1L);
    }

    @Test
    void applyRawRetentionReplacesPolicyWhenValueChanges() throws SQLException {
        String url = freshDatabaseUrl();
        new AnalyticsDatabase(config(url, 90)).bootstrap();

        new AnalyticsDatabase(config(url, 30)).applyRawRetention();

        assertThat(retentionDropAfter(url)).isEqualTo("30 days");
        assertThat(scalar(url, "SELECT count(*) FROM timescaledb_information.jobs "
                + "WHERE proc_name = 'policy_retention' AND hypertable_name = 'analytics_events'")).isEqualTo(1L);
    }

    @Test
    void applyRawRetentionFailsWhenMigrationNotRun() throws SQLException {
        AnalyticsDatabase database = new AnalyticsDatabase(config(freshDatabaseUrl(), 90));

        assertThatThrownBy(database::applyRawRetention)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Failed to apply analytics raw retention policy")
                .hasCauseInstanceOf(SQLException.class);
    }

    private static AnalyticsDbConfig config(String url, int retentionDays) {
        return new AnalyticsDbConfig(url, retentionDays);
    }

    private static String freshDatabaseUrl() throws SQLException {
        String name = "analytics_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection admin = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
             Statement statement = admin.createStatement()) {
            statement.execute("CREATE DATABASE " + name);
        }
        return "jdbc:postgresql://%s:%d/%s?user=%s&password=%s".formatted(
                POSTGRES.getHost(), POSTGRES.getMappedPort(5432), name,
                POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    private static Connection connect(String url) throws SQLException {
        return DriverManager.getConnection(url);
    }

    private static Object scalar(String url, String sql) throws SQLException {
        try (Connection connection = connect(url);
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(sql)) {
            rows.next();
            return rows.getObject(1);
        }
    }

    private static int insertEvent(String url, LocalDate eventDate, UUID eventId, String eventType)
            throws SQLException {
        try (Connection connection = connect(url);
             PreparedStatement insert = connection.prepareStatement(INSERT_EVENT_SQL)) {
            insert.setObject(1, eventDate);
            insert.setObject(2, eventId);
            insert.setString(3, eventType);
            insert.setObject(4, eventDate.atStartOfDay().atOffset(ZoneOffset.UTC));
            return insert.executeUpdate();
        }
    }

    private static long rowsOn(String url, LocalDate date) throws SQLException {
        try (Connection connection = connect(url);
             PreparedStatement count = connection.prepareStatement(
                     "SELECT count(*) FROM analytics_events WHERE event_date = ?")) {
            count.setObject(1, date);
            try (ResultSet rows = count.executeQuery()) {
                rows.next();
                return rows.getLong(1);
            }
        }
    }

    private static String retentionDropAfter(String url) throws SQLException {
        return (String) scalar(url, """
                SELECT config ->> 'drop_after' FROM timescaledb_information.jobs
                WHERE proc_name = 'policy_retention' AND hypertable_name = 'analytics_events'
                """);
    }

    private static void runRetentionJob(String url) throws SQLException {
        try (Connection connection = connect(url)) {
            int jobId;
            try (Statement statement = connection.createStatement();
                 ResultSet rows = statement.executeQuery(RETENTION_JOB_ID_SQL)) {
                rows.next();
                jobId = rows.getInt(1);
            }
            try (PreparedStatement call = connection.prepareStatement("CALL run_job(?)")) {
                call.setInt(1, jobId);
                call.execute();
            }
        }
    }
}
