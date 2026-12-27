package com.urlshortener.analytics.worker.repository;

import com.urlshortener.analytics.db.AnalyticsDataSourceFactory;
import com.urlshortener.analytics.db.AnalyticsDatabase;
import com.urlshortener.analytics.db.AnalyticsDbConfig;
import com.urlshortener.analytics.worker.testdata.EventJson;
import com.urlshortener.analytics.worker.testdata.TimescaleDatabase;
import com.urlshortener.events.codec.LinkEventParser;
import com.urlshortener.events.model.LinkEvent;
import com.zaxxer.hikari.HikariDataSource;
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
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers
class JdbiEventRepositoryTest {

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = TimescaleDatabase.newContainer();

    private static HikariDataSource dataSource;
    private JdbiEventRepository repository;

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
    void truncateAndCreateRepository() throws SQLException {
        execute("TRUNCATE analytics_events, analytics_links");
        repository = new JdbiEventRepository(dataSource);
    }

    @Test
    void storesEveryEventTypeWithItsColumnsAndCreatesLinkRow() throws SQLException {
        String createdId = EventJson.newEventId();
        String redirectedId = EventJson.newEventId();
        String notFoundId = EventJson.newEventId();
        List<LinkEvent> events = parse(
                EventJson.created(createdId, "aB3xY"),
                EventJson.redirected(redirectedId, "aB3xY"),
                EventJson.notFound(notFoundId, "zZ9yY"));

        assertThat(repository.insertBatch(events)).isEqualTo(new WriteResult(3, 0));

        assertThat(scalar("SELECT count(*) FROM analytics_events")).isEqualTo(3L);
        assertThat(scalar("SELECT owner FROM analytics_links WHERE short_code = 'aB3xY'")).isEqualTo("alice");
        assertThat(scalar("SELECT count(*) FROM analytics_links")).isEqualTo(1L);
        assertThat(scalar("SELECT event_date::text FROM analytics_events WHERE event_id = ?::uuid", createdId))
                .isEqualTo("2026-12-27");
        assertThat(scalar("SELECT event_type FROM analytics_events WHERE event_id = ?::uuid", createdId))
                .isEqualTo("link_created");
        assertThat(scalar("SELECT owner FROM analytics_events WHERE event_id = ?::uuid", createdId))
                .isEqualTo("alice");
        assertThat(scalar("SELECT status_code FROM analytics_events WHERE event_id = ?::uuid", redirectedId))
                .isEqualTo(302);
        assertThat(scalar("SELECT device_type FROM analytics_events WHERE event_id = ?::uuid", redirectedId))
                .isEqualTo("mobile");
        assertThat(scalar("SELECT os_type FROM analytics_events WHERE event_id = ?::uuid", redirectedId))
                .isEqualTo("android");
        assertThat(scalar("SELECT browser FROM analytics_events WHERE event_id = ?::uuid", redirectedId))
                .isEqualTo("chrome");
        assertThat(scalar("SELECT visitor_hash FROM analytics_events WHERE event_id = ?::uuid", redirectedId))
                .isEqualTo(EventJson.VISITOR_HASH);
        assertThat(scalar("SELECT status_code FROM analytics_events WHERE event_id = ?::uuid", notFoundId))
                .isEqualTo(404);
        assertThat(scalar("SELECT owner FROM analytics_events WHERE event_id = ?::uuid", notFoundId)).isNull();
    }

    @Test
    void emptyBatchWritesNothing() {
        assertThat(repository.insertBatch(List.of())).isEqualTo(new WriteResult(0, 0));
    }

    @Test
    void replayedEventIsCountedAsConflictAndStoredOnce() throws SQLException {
        String eventId = EventJson.newEventId();
        List<LinkEvent> events = parse(EventJson.created(eventId, "aB3xY"));

        assertThat(repository.insertBatch(events)).isEqualTo(new WriteResult(1, 0));
        assertThat(repository.insertBatch(events)).isEqualTo(new WriteResult(0, 1));

        assertThat(scalar("SELECT count(*) FROM analytics_events")).isEqualTo(1L);
    }

    @Test
    void firstLinkCreationWinsWhenShortCodeIsCreatedAgain() throws SQLException {
        repository.insertBatch(parse(EventJson.created(EventJson.newEventId(), "aB3xY", "alice")));

        repository.insertBatch(parse(EventJson.created(EventJson.newEventId(), "aB3xY", "mallory")));

        assertThat(scalar("SELECT count(*) FROM analytics_events")).isEqualTo(2L);
        assertThat(scalar("SELECT count(*) FROM analytics_links")).isEqualTo(1L);
        assertThat(scalar("SELECT owner FROM analytics_links WHERE short_code = 'aB3xY'")).isEqualTo("alice");
    }

    @Test
    void failedLinkWriteRollsBackTheWholeBatch() throws SQLException {
        installLinkInsertFailure();
        try {
            List<LinkEvent> events = parse(
                    EventJson.created(EventJson.newEventId(), "aB3xY"),
                    EventJson.notFound(EventJson.newEventId(), "zZ9yY"));

            assertThatThrownBy(() -> repository.insertBatch(events))
                    .isInstanceOf(AnalyticsWriteException.class)
                    .hasMessage("analytics batch write failed")
                    .hasCauseInstanceOf(SQLException.class);
        } finally {
            removeLinkInsertFailure();
        }

        assertThat(scalar("SELECT count(*) FROM analytics_events")).isEqualTo(0L);
        assertThat(scalar("SELECT count(*) FROM analytics_links")).isEqualTo(0L);
    }

    @Test
    void closedPoolSurfacesAsAnalyticsWriteException() {
        HikariDataSource closed = AnalyticsDataSourceFactory.create(
                new AnalyticsDbConfig(TimescaleDatabase.jdbcUrl(POSTGRES), 90));
        closed.close();
        JdbiEventRepository broken = new JdbiEventRepository(closed);

        assertThatThrownBy(() -> broken.insertBatch(parse(EventJson.notFound(EventJson.newEventId(), "zZ9yY"))))
                .isInstanceOf(AnalyticsWriteException.class)
                .hasCauseInstanceOf(SQLException.class);
    }

    private static List<LinkEvent> parse(String... json) {
        return Arrays.stream(json).map(LinkEventParser::parse).toList();
    }

    private static void installLinkInsertFailure() throws SQLException {
        execute("""
                CREATE OR REPLACE FUNCTION fail_link_insert() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN RAISE EXCEPTION 'forced link failure'; END $$
                """);
        execute("CREATE TRIGGER fail_links BEFORE INSERT ON analytics_links "
                + "FOR EACH ROW EXECUTE FUNCTION fail_link_insert()");
    }

    private static void removeLinkInsertFailure() throws SQLException {
        execute("DROP TRIGGER IF EXISTS fail_links ON analytics_links");
        execute("DROP FUNCTION IF EXISTS fail_link_insert()");
    }

    private static void execute(String sql) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.execute();
        }
    }

    private static Object scalar(String sql, Object... params) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                statement.setObject(i + 1, params[i]);
            }
            try (ResultSet rows = statement.executeQuery()) {
                rows.next();
                return rows.getObject(1);
            }
        }
    }
}
