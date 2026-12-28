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
import com.urlshortener.utils.ErrorUtils;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class AnalyticsService {

    private static final String TIMEZONE = "UTC";

    private final AnalyticsRepository repository;

    public AnalyticsService(AnalyticsRepository repository) {
        this.repository = repository;
    }

    public Result<AnalyticsOverviewResponse> overview(DateRange range) {
        AnalyticsOverviewResponse.Kpis kpis = new AnalyticsOverviewResponse.Kpis(
                repository.sumClicks(range),
                repository.countLinksCreated(range),
                repository.countActiveLinks(range)
        );
        List<AnalyticsOverviewResponse.TrendPoint> trend = trend(range, repository.dailyClicks(range));
        return Result.success(new AnalyticsOverviewResponse(true,
                new AnalyticsOverviewResponse.Data(text(range.from()), text(range.to()), kpis, trend)));
    }

    public Result<AnalyticsLinksResponse> links(DateRange range, String shortCode, int page, int size) {
        if (!isKnownShortCode(shortCode)) {
            return Result.error(ErrorUtils.analyticsShortCodeNotFound());
        }
        long total = repository.countLinks(range, shortCode);
        long offset = (long) (page - 1) * size;
        List<AnalyticsLinksResponse.Item> items = repository.linkPage(range, shortCode, size, offset)
                .stream()
                .map(AnalyticsService::linkItem)
                .toList();
        return Result.success(new AnalyticsLinksResponse(true,
                new AnalyticsLinksResponse.Data(text(range.from()), text(range.to()), page, size, total, items)));
    }

    public Result<AnalyticsBreakdownResponse> breakdown(DateRange range, String dim) {
        List<AnalyticsBreakdownResponse.Item> items = repository.breakdown(dim, range)
                .stream()
                .map(AnalyticsService::breakdownItem)
                .toList();
        return Result.success(new AnalyticsBreakdownResponse(true,
                new AnalyticsBreakdownResponse.Data(text(range.from()), text(range.to()), dim, items)));
    }

    public Result<AnalyticsHeatmapResponse> heatmap(DateRange range) {
        List<AnalyticsHeatmapResponse.Cell> cells = repository.heatmap(range)
                .stream()
                .map(AnalyticsService::heatmapCell)
                .toList();
        return Result.success(new AnalyticsHeatmapResponse(true,
                new AnalyticsHeatmapResponse.Data(text(range.from()), text(range.to()), TIMEZONE, cells)));
    }

    private boolean isKnownShortCode(String shortCode) {
        return shortCode == null || repository.exists(shortCode);
    }

    private static List<AnalyticsOverviewResponse.TrendPoint> trend(DateRange range, List<DailyClicks> daily) {
        Map<LocalDate, DailyClicks> byDate = daily.stream()
                .collect(Collectors.toMap(DailyClicks::statDate, Function.identity()));
        return Stream.iterate(range.from(), date -> date.plusDays(1))
                .limit(ChronoUnit.DAYS.between(range.from(), range.to()) + 1)
                .map(date -> trendPoint(date, byDate.get(date)))
                .toList();
    }

    private static AnalyticsOverviewResponse.TrendPoint trendPoint(LocalDate date, DailyClicks day) {
        if (day == null) {
            return new AnalyticsOverviewResponse.TrendPoint(text(date), 0);
        }
        return new AnalyticsOverviewResponse.TrendPoint(text(date), day.clicks());
    }

    private static AnalyticsLinksResponse.Item linkItem(LinkClicks link) {
        return new AnalyticsLinksResponse.Item(link.shortCode(), link.clicks(), text(link.lastClickedAt()));
    }

    private static AnalyticsBreakdownResponse.Item breakdownItem(DimensionClicks dimension) {
        return new AnalyticsBreakdownResponse.Item(dimension.value(), dimension.clicks());
    }

    private static AnalyticsHeatmapResponse.Cell heatmapCell(HeatmapCell cell) {
        return new AnalyticsHeatmapResponse.Cell(cell.daysOfWeek(), cell.hour(), cell.clicks());
    }

    private static String text(LocalDate date) {
        return date.toString();
    }

    private static String text(Instant instant) {
        return instant == null ? null : instant.toString();
    }
}
