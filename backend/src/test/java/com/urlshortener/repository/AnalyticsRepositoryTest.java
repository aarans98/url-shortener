package com.urlshortener.repository;

import com.urlshortener.instrumentation.InstrumentationService;
import com.urlshortener.model.DailyClicks;
import com.urlshortener.model.DateRange;
import com.urlshortener.model.DimensionClicks;
import com.urlshortener.model.HeatmapCell;
import com.urlshortener.model.LinkClicks;
import org.flywaydb.core.Flyway;
import org.jdbi.v3.core.Handle;
import org.jdbi.v3.core.Jdbi;
import org.jdbi.v3.sqlobject.SqlObjectPlugin;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.containers.wait.strategy.WaitAllStrategy;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AnalyticsRepositoryTest {

    private static final DockerImageName TIMESCALE_IMAGE =
            DockerImageName.parse("timescale/timescaledb:2.17.2-pg16").asCompatibleSubstituteFor("postgres");

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(TIMESCALE_IMAGE)
            .waitingFor(new WaitAllStrategy()
                    .withStrategy(Wait.forSuccessfulCommand("pg_isready -h 127.0.0.1"))
                    .withStrategy(Wait.forListeningPort())
                    .withStartupTimeout(Duration.ofSeconds(120)));

    private static final String OWNER = "alice";
    private static final DateRange JANUARY = new DateRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31));

    private AnalyticsRepository repository;

    @BeforeAll
    void migrateAndSeed() {
        String url = "jdbc:postgresql://%s:%d/%s?user=%s&password=%s".formatted(
                POSTGRES.getHost(), POSTGRES.getMappedPort(5432), POSTGRES.getDatabaseName(),
                POSTGRES.getUsername(), POSTGRES.getPassword());
        Flyway.configure().dataSource(url, null, null).locations("classpath:db/analytics").load().migrate();

        Jdbi jdbi = Jdbi.create(url).installPlugin(new SqlObjectPlugin());
        seed(jdbi);
        repository = new AnalyticsRepository(jdbi, InstrumentationService.noop());
    }

    @Test
    void sumsClicksOfEveryLink() {
        assertThat(repository.sumClicks(JANUARY)).isEqualTo(109);
    }

    @Test
    void countsLinksCreatedInRange() {
        assertThat(repository.countLinksCreated(JANUARY)).isEqualTo(4);
    }

    @Test
    void countsLinksWithClicksInRange() {
        assertThat(repository.countActiveLinks(JANUARY)).isEqualTo(4);
    }

    @Test
    void returnsDailyClicksOrderedByDate() {
        List<DailyClicks> daily = repository.dailyClicks(JANUARY);

        assertThat(daily).containsExactly(
                new DailyClicks(LocalDate.of(2026, 1, 10), 106),
                new DailyClicks(LocalDate.of(2026, 1, 11), 2),
                new DailyClicks(LocalDate.of(2026, 1, 15), 1));
    }

    @Test
    void reportsWhetherShortCodeExistsIncludingZeroClickLinks() {
        assertThat(repository.exists("own1")).isTrue();
        assertThat(repository.exists("own3")).isTrue();
        assertThat(repository.exists("other")).isTrue();
        assertThat(repository.exists("missing")).isFalse();
    }

    @Test
    void countsLinksWithClicksOptionallyFilteredByShortCode() {
        assertThat(repository.countLinks(JANUARY, null)).isEqualTo(4);
        assertThat(repository.countLinks(JANUARY, "own1")).isEqualTo(1);
        assertThat(repository.countLinks(JANUARY, "own3")).isZero();
    }

    @Test
    void pagesLinksOrderedByClicksThenShortCode() {
        List<LinkClicks> firstPage = repository.linkPage(JANUARY, null, 10, 0);

        assertThat(firstPage).containsExactly(
                new LinkClicks("other", 100, Instant.parse("2026-01-10T12:00:00Z")),
                new LinkClicks("own1", 7, Instant.parse("2026-01-11T08:00:00Z")),
                new LinkClicks("own2", 1, Instant.parse("2026-01-10T09:00:00Z")),
                new LinkClicks("own4", 1, null));
    }

    @Test
    void returnsLaterPageAndFiltersByShortCode() {
        assertThat(repository.linkPage(JANUARY, null, 1, 3))
                .containsExactly(new LinkClicks("own4", 1, null));
        assertThat(repository.linkPage(JANUARY, "own2", 20, 0))
                .containsExactly(new LinkClicks("own2", 1, Instant.parse("2026-01-10T09:00:00Z")));
    }

    @Test
    void breaksDownClicksByDimension() {
        assertThat(repository.breakdown("device_type", JANUARY)).containsExactly(
                new DimensionClicks("desktop", 105),
                new DimensionClicks("mobile", 2));
        assertThat(repository.breakdown("browser", JANUARY))
                .containsExactly(new DimensionClicks("chrome", 5));
    }

    @Test
    void groupsRedirectsByUtcWeekdayAndHour() {
        assertThat(repository.heatmap(JANUARY)).containsExactlyInAnyOrder(
                new HeatmapCell(1, 14, 4),
                new HeatmapCell(2, 0, 1));
    }

    @Test
    void limitsHeatmapToRequestedDates() {
        DateRange secondDay = new DateRange(LocalDate.of(2026, 1, 6), LocalDate.of(2026, 1, 6));

        assertThat(repository.heatmap(secondDay)).containsExactly(new HeatmapCell(2, 0, 1));
    }

    private static void seed(Jdbi jdbi) {
        jdbi.useHandle(handle -> {
            link(handle, "own1", OWNER, "2026-01-05T10:00:00Z");
            link(handle, "own2", OWNER, "2026-01-20T10:00:00Z");
            link(handle, "own3", OWNER, "2025-06-01T00:00:00Z");
            link(handle, "own4", OWNER, "2026-01-02T00:00:00Z");
            link(handle, "other", "bob", "2026-01-05T10:00:00Z");

            stat(handle, "2026-01-10", "own1", 5, 3, "2026-01-10T12:00:00Z");
            stat(handle, "2026-01-11", "own1", 2, 2, "2026-01-11T08:00:00Z");
            stat(handle, "2026-01-10", "own2", 1, 1, "2026-01-10T09:00:00Z");
            stat(handle, "2026-01-10", "own3", 0, 0, null);
            stat(handle, "2026-01-15", "own4", 1, 1, null);
            stat(handle, "2026-01-10", "other", 100, 50, "2026-01-10T12:00:00Z");

            dim(handle, "2026-01-10", "own1", "device_type", "desktop", 4);
            dim(handle, "2026-01-11", "own1", "device_type", "mobile", 2);
            dim(handle, "2026-01-10", "own2", "device_type", "desktop", 1);
            dim(handle, "2026-01-10", "own1", "browser", "chrome", 5);
            dim(handle, "2026-01-10", "other", "device_type", "desktop", 100);

            event(handle, "link_redirected", "own1", "2026-01-05T14:10:00Z");
            event(handle, "link_redirected", "own1", "2026-01-05T14:10:00Z");
            event(handle, "link_redirected", "own1", "2026-01-05T14:50:00Z");
            event(handle, "link_created", "own1", "2026-01-05T14:00:00Z");
            event(handle, "link_redirected", "other", "2026-01-05T14:00:00Z");
            event(handle, "link_redirected", "own2", "2026-01-06T00:30:00Z");
        });
    }

    private static void link(Handle handle, String shortCode, String owner, String createdAt) {
        handle.execute("""
                INSERT INTO analytics_links (short_code, owner, destination_host, created_at)
                VALUES (?, ?, 'example.com', CAST(? AS TIMESTAMPTZ))
                """, shortCode, owner, createdAt);
    }

    private static void stat(Handle handle, String date, String shortCode,
                             long clicks, long uniques, String lastClickedAt) {
        handle.execute("""
                INSERT INTO daily_link_stats (stat_date, short_code, clicks, unique_visitors, last_clicked_at)
                VALUES (CAST(? AS DATE), ?, ?, ?, CAST(? AS TIMESTAMPTZ))
                """, date, shortCode, clicks, uniques, lastClickedAt);
    }

    private static void dim(Handle handle, String date, String shortCode,
                            String dim, String value, long clicks) {
        handle.execute("""
                INSERT INTO daily_dim_stats (stat_date, short_code, dim, value, clicks)
                VALUES (CAST(? AS DATE), ?, ?, ?, ?)
                """, date, shortCode, dim, value, clicks);
    }

    private static void event(Handle handle, String eventType, String shortCode, String occurredAt) {
        handle.execute("""
                INSERT INTO analytics_events (event_date, event_id, schema_version, event_type, occurred_at, short_code)
                VALUES (CAST(CAST(? AS TIMESTAMPTZ) AT TIME ZONE 'UTC' AS DATE), CAST(? AS UUID), 1, ?,
                        CAST(? AS TIMESTAMPTZ), ?)
                """, occurredAt, UUID.randomUUID().toString(), eventType, occurredAt, shortCode);
    }
}
