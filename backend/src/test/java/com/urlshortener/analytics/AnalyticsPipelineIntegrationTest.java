package com.urlshortener.analytics;

import com.urlshortener.analytics.db.AnalyticsDataSourceFactory;
import com.urlshortener.analytics.db.AnalyticsDatabase;
import com.urlshortener.analytics.db.AnalyticsDbConfig;
import com.urlshortener.analytics.worker.derive.DeriveJob;
import com.urlshortener.contracts.AnalyticsBreakdownResponse;
import com.urlshortener.contracts.AnalyticsHeatmapResponse;
import com.urlshortener.contracts.AnalyticsLinksResponse;
import com.urlshortener.contracts.AnalyticsOverviewResponse;
import com.urlshortener.instrumentation.InstrumentationService;
import com.urlshortener.model.DateRange;
import com.urlshortener.repository.AnalyticsRepository;
import com.urlshortener.service.AnalyticsService;
import com.zaxxer.hikari.HikariDataSource;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.jdbi.v3.core.Handle;
import org.jdbi.v3.core.Jdbi;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.containers.wait.strategy.WaitAllStrategy;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AnalyticsPipelineIntegrationTest {

    private static final DockerImageName TIMESCALE_IMAGE =
            DockerImageName.parse("timescale/timescaledb:2.17.2-pg16").asCompatibleSubstituteFor("postgres");

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(TIMESCALE_IMAGE)
            .waitingFor(new WaitAllStrategy()
                    .withStrategy(Wait.forSuccessfulCommand("pg_isready -h 127.0.0.1"))
                    .withStrategy(Wait.forListeningPort())
                    .withStartupTimeout(Duration.ofSeconds(120)));

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-28T00:30:00Z"), ZoneOffset.UTC);
    private static final int LOOKBACK_DAYS = 3;
    private static final DateRange RANGE = new DateRange(LocalDate.of(2026, 12, 24), LocalDate.of(2026, 12, 27));
    private static final LocalDate REPLAYED_DATE = LocalDate.of(2026, 12, 26);
    private static final String ALICE = "alice";
    private static final String BOB = "bob";
    private static final List<String> AGGREGATE_TABLES =
            List.of("daily_link_stats", "daily_dim_stats", "daily_business_stats");

    private HikariDataSource dataSource;
    private Jdbi jdbi;
    private AnalyticsService service;
    private DeriveJob job;

    @BeforeAll
    void migrateAndOpenPool() {
        AnalyticsDbConfig config = new AnalyticsDbConfig(jdbcUrl(), 90);
        new AnalyticsDatabase(config).migrate();
        dataSource = AnalyticsDataSourceFactory.create(config);
        jdbi = AnalyticsDataSourceFactory.createJdbi(dataSource);
        service = new AnalyticsService(new AnalyticsRepository(jdbi, InstrumentationService.noop()));
    }

    @AfterAll
    void closePool() {
        dataSource.close();
    }

    @BeforeEach
    void seedRawEventsAndDerive() {
        jdbi.useHandle(handle -> handle.execute(
                "TRUNCATE analytics_events, analytics_links, daily_link_stats, daily_dim_stats, daily_business_stats"));
        jdbi.useHandle(AnalyticsPipelineIntegrationTest::seed);
        job = new DeriveJob(dataSource,
                new com.urlshortener.analytics.worker.instrumentation.InstrumentationService(new SimpleMeterRegistry()),
                CLOCK, LOOKBACK_DAYS);
        derive();
    }

    @Test
    void overviewKpisAndTrendMatchRawEvents() {
        AnalyticsOverviewResponse.Data data = service.overview(RANGE).data().data();

        assertThat(data.kpis()).isEqualTo(new AnalyticsOverviewResponse.Kpis(9, 3, 3));
        assertThat(data.trend()).containsExactly(
                new AnalyticsOverviewResponse.TrendPoint("2026-12-24", 0),
                new AnalyticsOverviewResponse.TrendPoint("2026-12-25", 3),
                new AnalyticsOverviewResponse.TrendPoint("2026-12-26", 3),
                new AnalyticsOverviewResponse.TrendPoint("2026-12-27", 3));
    }

    @Test
    void linkPageMatchesRawClicksPerLinkAcrossOwners() {
        AnalyticsLinksResponse.Data data = service.links(RANGE, null, 1, 10).data().data();

        assertThat(data.total()).isEqualTo(3);
        assertThat(data.items()).containsExactly(
                new AnalyticsLinksResponse.Item("a1", 4, "2026-12-26T09:05:00Z"),
                new AnalyticsLinksResponse.Item("a2", 3, "2026-12-27T18:46:00Z"),
                new AnalyticsLinksResponse.Item("b1", 2, "2026-12-27T20:00:00Z"));
    }

    @Test
    void linkFilterReturnsOnlyRequestedLink() {
        AnalyticsLinksResponse.Data data = service.links(RANGE, "a2", 1, 10).data().data();

        assertThat(data.total()).isEqualTo(1);
        assertThat(data.items()).containsExactly(
                new AnalyticsLinksResponse.Item("a2", 3, "2026-12-27T18:46:00Z"));
    }

    @Test
    void breakdownCountsMatchRawDimensions() {
        assertThat(breakdownItems("device_type")).containsExactly(
                new AnalyticsBreakdownResponse.Item("desktop", 4),
                new AnalyticsBreakdownResponse.Item("mobile", 4),
                new AnalyticsBreakdownResponse.Item("tablet", 1));
        assertThat(breakdownItems("os_type")).containsExactly(
                new AnalyticsBreakdownResponse.Item("android", 3),
                new AnalyticsBreakdownResponse.Item("ios", 2),
                new AnalyticsBreakdownResponse.Item("linux", 2),
                new AnalyticsBreakdownResponse.Item("windows", 2));
        assertThat(breakdownItems("browser")).containsExactly(
                new AnalyticsBreakdownResponse.Item("chrome", 4),
                new AnalyticsBreakdownResponse.Item("firefox", 3),
                new AnalyticsBreakdownResponse.Item("safari", 2));
    }

    @Test
    void heatmapCountsMatchRawRedirectsByUtcWeekdayAndHour() {
        assertThat(service.heatmap(RANGE).data().data().cells()).containsExactlyInAnyOrder(
                new AnalyticsHeatmapResponse.Cell(5, 14, 2),
                new AnalyticsHeatmapResponse.Cell(5, 23, 1),
                new AnalyticsHeatmapResponse.Cell(6, 0, 1),
                new AnalyticsHeatmapResponse.Cell(6, 8, 1),
                new AnalyticsHeatmapResponse.Cell(6, 9, 1),
                new AnalyticsHeatmapResponse.Cell(0, 18, 2),
                new AnalyticsHeatmapResponse.Cell(0, 20, 1));
    }

    @Test
    void rerunWithoutDeletionGivesIdenticalAggregates() {
        List<List<String>> before = aggregates();
        assertThat(before).allSatisfy(table -> assertThat(table).isNotEmpty());

        derive();

        assertThat(aggregates()).isEqualTo(before);
    }

    @Test
    void deletingOneDateAndRerunningRestoresIdenticalAggregates() {
        List<List<String>> before = aggregates();

        jdbi.useHandle(handle -> deleteAggregates(handle, REPLAYED_DATE));
        assertThat(aggregates()).isNotEqualTo(before);

        derive();

        assertThat(aggregates()).isEqualTo(before);
    }

    private void derive() {
        assertThat(job.run()).isEqualTo(DeriveJob.Outcome.SUCCEEDED);
    }

    private List<AnalyticsBreakdownResponse.Item> breakdownItems(String dim) {
        return service.breakdown(RANGE, dim).data().data().items();
    }

    private List<List<String>> aggregates() {
        return AGGREGATE_TABLES.stream().map(this::rows).toList();
    }

    private List<String> rows(String table) {
        return jdbi.withHandle(handle -> handle.createQuery(
                        "SELECT row_to_json(t)::text FROM (SELECT * FROM " + table + ") t ORDER BY 1")
                .mapTo(String.class)
                .list());
    }

    private String jdbcUrl() {
        return "jdbc:postgresql://%s:%d/%s?user=%s&password=%s".formatted(
                POSTGRES.getHost(), POSTGRES.getMappedPort(5432), POSTGRES.getDatabaseName(),
                POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    private static void deleteAggregates(Handle handle, LocalDate statDate) {
        for (String table : AGGREGATE_TABLES) {
            handle.execute("DELETE FROM " + table + " WHERE stat_date = ?", statDate);
        }
    }

    private static void seed(Handle handle) {
        link(handle, "a1", ALICE, "2026-12-25T09:00:00Z");
        link(handle, "a2", ALICE, "2026-12-26T11:00:00Z");
        link(handle, "a3", ALICE, "2026-12-20T00:00:00Z");
        link(handle, "b1", BOB, "2026-12-26T08:00:00Z");
        seedAliceEvents(handle);
        seedBobEvents(handle);
    }

    private static void seedAliceEvents(Handle handle) {
        created(handle, "a1", "2026-12-25T09:00:00Z");
        redirect(handle, "a1", "2026-12-25T14:10:00Z", "v1", "mobile", "android", "chrome");
        redirect(handle, "a1", "2026-12-25T14:50:00Z", "v1", "mobile", "android", "chrome");
        redirect(handle, "a1", "2026-12-25T23:30:00Z", "v2", "desktop", "windows", "firefox");
        created(handle, "a2", "2026-12-26T11:00:00Z");
        redirect(handle, "a2", "2026-12-26T00:15:00Z", "v1", "desktop", "windows", "chrome");
        redirect(handle, "a1", "2026-12-26T09:05:00Z", "v3", "mobile", "ios", "safari");
        notFound(handle, "2026-12-26T09:06:00Z");
        redirect(handle, "a2", "2026-12-27T18:45:00Z", "v2", "desktop", "linux", "firefox");
        redirect(handle, "a2", "2026-12-27T18:46:00Z", "v2", "desktop", "linux", "firefox");
        notFound(handle, "2026-12-27T03:00:00Z");
    }

    private static void seedBobEvents(Handle handle) {
        created(handle, "b1", "2026-12-26T08:00:00Z");
        redirect(handle, "b1", "2026-12-26T08:30:00Z", "v1", "mobile", "android", "chrome");
        redirect(handle, "b1", "2026-12-27T20:00:00Z", "v9", "tablet", "ios", "safari");
    }

    private static void link(Handle handle, String shortCode, String owner, String createdAt) {
        handle.execute("""
                INSERT INTO analytics_links (short_code, owner, destination_host, created_at)
                VALUES (?, ?, 'example.com', CAST(? AS TIMESTAMPTZ))
                """, shortCode, owner, createdAt);
    }

    private static void created(Handle handle, String shortCode, String occurredAt) {
        event(handle, "link_created", shortCode, occurredAt, null, null, null, null);
    }

    private static void notFound(Handle handle, String occurredAt) {
        event(handle, "link_not_found", "ghost", occurredAt, null, null, null, null);
    }

    private static void redirect(Handle handle, String shortCode, String occurredAt,
                                 String visitor, String device, String os, String browser) {
        event(handle, "link_redirected", shortCode, occurredAt, visitor, device, os, browser);
    }

    private static void event(Handle handle, String eventType, String shortCode, String occurredAt,
                              String visitor, String device, String os, String browser) {
        handle.execute("""
                INSERT INTO analytics_events (event_date, event_id, schema_version, event_type, occurred_at, short_code,
                                              visitor_hash, device_type, os_type, browser)
                VALUES (CAST(CAST(? AS TIMESTAMPTZ) AT TIME ZONE 'UTC' AS DATE), CAST(? AS UUID), 1, ?,
                        CAST(? AS TIMESTAMPTZ), ?, ?, ?, ?, ?)
                """, occurredAt, UUID.randomUUID().toString(), eventType, occurredAt, shortCode,
                visitor, device, os, browser);
    }
}
