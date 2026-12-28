package com.urlshortener.controller;

import com.urlshortener.contracts.AnalyticsBreakdownResponse;
import com.urlshortener.contracts.AnalyticsHeatmapResponse;
import com.urlshortener.contracts.AnalyticsLinksResponse;
import com.urlshortener.contracts.AnalyticsOverviewResponse;
import com.urlshortener.exception.ApiException;
import com.urlshortener.model.DateRange;
import com.urlshortener.model.Result;
import com.urlshortener.service.AnalyticsService;
import com.urlshortener.utils.ErrorUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import spark.Request;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AnalyticsControllerTest {

    private static final DateRange JANUARY = new DateRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31));
    private static final Map<String, String> JANUARY_PARAMS = Map.of("from", "2026-01-01", "to", "2026-01-31");

    private AnalyticsService service;
    private AnalyticsController controller;

    @BeforeEach
    void setUp() {
        service = mock(AnalyticsService.class);
        controller = new AnalyticsController(service);
    }

    @Test
    void overviewReturnsServiceResult() {
        AnalyticsOverviewResponse body = new AnalyticsOverviewResponse(true,
                new AnalyticsOverviewResponse.Data("2026-01-01", "2026-01-31",
                        new AnalyticsOverviewResponse.Kpis(9, 3, 3), List.of()));
        when(service.overview(JANUARY)).thenReturn(Result.success(body));

        Result<AnalyticsOverviewResponse> result = controller.overview(request(JANUARY_PARAMS));

        assertThat(result.data()).isEqualTo(body);
    }

    @Test
    void overviewRejectsRangeOverNinetyDays() {
        Result<AnalyticsOverviewResponse> result = controller.overview(
                request(Map.of("from", "2026-01-01", "to", "2026-04-01")));

        assertClientError(result, "date_range", "Date range exceeds 90 days");
        verifyNoServiceCall();
    }

    @Test
    void heatmapRejectsRangeOverThirtyDays() {
        Result<AnalyticsHeatmapResponse> result = controller.heatmap(request(JANUARY_PARAMS));

        assertClientError(result, "date_range", "Date range exceeds 30 days");
        verifyNoServiceCall();
    }

    @Test
    void rejectsMissingDates() {
        Result<AnalyticsBreakdownResponse> result = controller.breakdown(request(Map.of("dim", "browser")));

        assertClientError(result, "date_range", "Date must be YYYY-MM-DD");
        verifyNoServiceCall();
    }

    @Test
    void breakdownRejectsUnknownDimension() {
        Map<String, String> params = Map.of("from", "2026-01-01", "to", "2026-01-31", "dim", "country");

        Result<AnalyticsBreakdownResponse> result = controller.breakdown(request(params));

        assertClientError(result, "dim", "Dimension must be device_type, os_type, or browser");
        verifyNoServiceCall();
    }

    @Test
    void breakdownPassesValidatedDimensionToService() {
        AnalyticsBreakdownResponse body = new AnalyticsBreakdownResponse(true,
                new AnalyticsBreakdownResponse.Data("2026-01-01", "2026-01-31", "browser", List.of()));
        when(service.breakdown(JANUARY, "browser")).thenReturn(Result.success(body));
        Map<String, String> params = Map.of("from", "2026-01-01", "to", "2026-01-31", "dim", "browser");

        Result<AnalyticsBreakdownResponse> result = controller.breakdown(request(params));

        assertThat(result.data()).isEqualTo(body);
    }

    @Test
    void heatmapReturnsServiceResult() {
        DateRange week = new DateRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 7));
        AnalyticsHeatmapResponse body = new AnalyticsHeatmapResponse(true,
                new AnalyticsHeatmapResponse.Data("2026-01-01", "2026-01-07", "UTC", List.of()));
        when(service.heatmap(week)).thenReturn(Result.success(body));

        Result<AnalyticsHeatmapResponse> result = controller.heatmap(
                request(Map.of("from", "2026-01-01", "to", "2026-01-07")));

        assertThat(result.data()).isEqualTo(body);
    }

    @Test
    void linksDefaultsPageAndSizeAndPassesShortCode() {
        AnalyticsLinksResponse body = new AnalyticsLinksResponse(true,
                new AnalyticsLinksResponse.Data("2026-01-01", "2026-01-31", 1, 20, 0, List.of()));
        when(service.links(JANUARY, "own1", 1, 20)).thenReturn(Result.success(body));
        Map<String, String> params = Map.of("from", "2026-01-01", "to", "2026-01-31", "short_code", "own1");

        Result<AnalyticsLinksResponse> result = controller.links(request(params));

        assertThat(result.data()).isEqualTo(body);
    }

    @Test
    void linksRejectsPageBelowOne() {
        Result<AnalyticsLinksResponse> result = controller.links(
                request(Map.of("from", "2026-01-01", "to", "2026-01-31", "page", "0")));

        assertClientError(result, "page", "Page must be an integer of at least 1");
        verifyNoServiceCall();
    }

    @Test
    void linksRejectsSizeAboveMaximum() {
        Result<AnalyticsLinksResponse> result = controller.links(
                request(Map.of("from", "2026-01-01", "to", "2026-01-31", "size", "101")));

        assertClientError(result, "size", "Size must be an integer from 1 to 100");
        verifyNoServiceCall();
    }

    @Test
    void linksPropagatesShortCodeNotFoundFromService() {
        when(service.links(any(), anyString(), anyInt(), anyInt()))
                .thenReturn(Result.error(ErrorUtils.analyticsShortCodeNotFound()));
        Map<String, String> params = Map.of("from", "2026-01-01", "to", "2026-01-31", "short_code", "nope");

        Result<AnalyticsLinksResponse> result = controller.links(request(params));

        assertThat(result.hasErrors()).isTrue();
        assertThat(result.error().status()).isEqualTo(404);
        assertThat(result.error().code()).isEqualTo("900404");
    }

    private void verifyNoServiceCall() {
        verifyNoInteractions(service);
    }

    private static void assertClientError(Result<?> result, String entity, String reason) {
        assertThat(result.hasErrors()).isTrue();
        ApiException error = result.error();
        assertThat(error.status()).isEqualTo(400);
        assertThat(error.entity()).isEqualTo(entity);
        assertThat(error.reason()).isEqualTo(reason);
    }

    private static Request request(Map<String, String> params) {
        Request request = mock(Request.class);
        params.forEach((name, value) -> when(request.queryParams(name)).thenReturn(value));
        return request;
    }
}
