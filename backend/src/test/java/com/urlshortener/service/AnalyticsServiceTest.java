package com.urlshortener.service;

import com.urlshortener.contracts.AnalyticsBreakdownResponse;
import com.urlshortener.contracts.AnalyticsHeatmapResponse;
import com.urlshortener.contracts.AnalyticsLinksResponse;
import com.urlshortener.contracts.AnalyticsOverviewResponse;
import com.urlshortener.model.DailyClicks;
import com.urlshortener.model.DateRange;
import com.urlshortener.model.DimensionClicks;
import com.urlshortener.model.HeatmapCell;
import com.urlshortener.model.LinkClicks;
import com.urlshortener.model.Result;
import com.urlshortener.repository.AnalyticsRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AnalyticsServiceTest {

    private static final DateRange JAN_10_TO_12 = new DateRange(LocalDate.of(2026, 1, 10), LocalDate.of(2026, 1, 12));

    private AnalyticsRepository repository;
    private AnalyticsService service;

    @BeforeEach
    void setUp() {
        repository = mock(AnalyticsRepository.class);
        service = new AnalyticsService(repository);
    }

    @Test
    void overviewMapsKpisAndZeroFillsMissingDays() {
        when(repository.sumClicks(JAN_10_TO_12)).thenReturn(9L);
        when(repository.countLinksCreated(JAN_10_TO_12)).thenReturn(3L);
        when(repository.countActiveLinks(JAN_10_TO_12)).thenReturn(2L);
        when(repository.dailyClicks(JAN_10_TO_12)).thenReturn(List.of(
                new DailyClicks(LocalDate.of(2026, 1, 10), 6),
                new DailyClicks(LocalDate.of(2026, 1, 12), 3)));

        AnalyticsOverviewResponse response = service.overview(JAN_10_TO_12).data();

        assertThat(response.success()).isTrue();
        assertThat(response.data().from()).isEqualTo("2026-01-10");
        assertThat(response.data().to()).isEqualTo("2026-01-12");
        assertThat(response.data().kpis()).isEqualTo(new AnalyticsOverviewResponse.Kpis(9, 3, 2));
        assertThat(response.data().trend()).containsExactly(
                new AnalyticsOverviewResponse.TrendPoint("2026-01-10", 6),
                new AnalyticsOverviewResponse.TrendPoint("2026-01-11", 0),
                new AnalyticsOverviewResponse.TrendPoint("2026-01-12", 3));
    }

    @Test
    void overviewReturnsSingleTrendPointForOneDayRange() {
        DateRange oneDay = new DateRange(LocalDate.of(2026, 1, 10), LocalDate.of(2026, 1, 10));
        when(repository.dailyClicks(oneDay)).thenReturn(List.of());

        AnalyticsOverviewResponse response = service.overview(oneDay).data();

        assertThat(response.data().trend())
                .containsExactly(new AnalyticsOverviewResponse.TrendPoint("2026-01-10", 0));
    }

    @Test
    void linksRejectsUnknownShortCode() {
        when(repository.exists("other")).thenReturn(false);

        Result<AnalyticsLinksResponse> result = service.links(JAN_10_TO_12, "other", 1, 20);

        assertThat(result.hasErrors()).isTrue();
        assertThat(result.error().status()).isEqualTo(404);
        assertThat(result.error().code()).isEqualTo("900404");
        assertThat(result.error().entity()).isEqualTo("short_code");
        verify(repository, never()).countLinks(any(), anyString());
    }

    @Test
    void linksSkipsExistenceCheckWithoutShortCode() {
        when(repository.countLinks(JAN_10_TO_12, null)).thenReturn(1L);
        when(repository.linkPage(JAN_10_TO_12, null, 20, 0)).thenReturn(List.of());

        AnalyticsLinksResponse response = service.links(JAN_10_TO_12, null, 1, 20).data();

        verify(repository, never()).exists(anyString());
        assertThat(response.data().total()).isEqualTo(1);
        assertThat(response.data().items()).isEmpty();
    }

    @Test
    void linksMapsItemsAndComputesOffsetFromPage() {
        Instant lastClicked = Instant.parse("2026-01-11T08:00:00Z");
        when(repository.exists("own1")).thenReturn(true);
        when(repository.countLinks(JAN_10_TO_12, "own1")).thenReturn(41L);
        when(repository.linkPage(JAN_10_TO_12, "own1", 20, 40L)).thenReturn(List.of(
                new LinkClicks("own1", 7, lastClicked),
                new LinkClicks("own1b", 1, null)));

        AnalyticsLinksResponse response = service.links(JAN_10_TO_12, "own1", 3, 20).data();

        assertThat(response.data().page()).isEqualTo(3);
        assertThat(response.data().size()).isEqualTo(20);
        assertThat(response.data().total()).isEqualTo(41);
        assertThat(response.data().items()).containsExactly(
                new AnalyticsLinksResponse.Item("own1", 7, "2026-01-11T08:00:00Z"),
                new AnalyticsLinksResponse.Item("own1b", 1, null));
    }

    @Test
    void breakdownMapsDimensionItems() {
        when(repository.breakdown("device_type", JAN_10_TO_12)).thenReturn(List.of(
                new DimensionClicks("desktop", 5),
                new DimensionClicks("mobile", 2)));

        AnalyticsBreakdownResponse response = service.breakdown(JAN_10_TO_12, "device_type").data();

        assertThat(response.data().dim()).isEqualTo("device_type");
        assertThat(response.data().items()).containsExactly(
                new AnalyticsBreakdownResponse.Item("desktop", 5),
                new AnalyticsBreakdownResponse.Item("mobile", 2));
    }

    @Test
    void heatmapMapsCellsAndReportsUtc() {
        when(repository.heatmap(JAN_10_TO_12)).thenReturn(List.of(new HeatmapCell(1, 14, 3)));

        AnalyticsHeatmapResponse response = service.heatmap(JAN_10_TO_12).data();

        assertThat(response.data().timezone()).isEqualTo("UTC");
        assertThat(response.data().cells())
                .containsExactly(new AnalyticsHeatmapResponse.Cell(1, 14, 3));
        verify(repository).heatmap(JAN_10_TO_12);
    }
}
