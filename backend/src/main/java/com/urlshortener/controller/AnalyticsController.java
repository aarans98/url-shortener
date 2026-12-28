package com.urlshortener.controller;

import com.urlshortener.contracts.AnalyticsBreakdownResponse;
import com.urlshortener.contracts.AnalyticsHeatmapResponse;
import com.urlshortener.contracts.AnalyticsLinksResponse;
import com.urlshortener.contracts.AnalyticsOverviewResponse;
import com.urlshortener.model.DateRange;
import com.urlshortener.model.Result;
import com.urlshortener.service.AnalyticsService;
import com.urlshortener.validators.AnalyticsQueryValidator;
import spark.Request;

import static com.urlshortener.validators.AnalyticsQueryValidator.MAX_HEATMAP_RANGE_DAYS;
import static com.urlshortener.validators.AnalyticsQueryValidator.MAX_RANGE_DAYS;

public final class AnalyticsController {

    public static final String ENDPOINT_OVERVIEW = "overview";
    public static final String ENDPOINT_LINKS = "links";
    public static final String ENDPOINT_BREAKDOWN = "breakdown";
    public static final String ENDPOINT_HEATMAP = "heatmap";

    private final AnalyticsService service;
    private final AnalyticsQueryValidator validator;

    public AnalyticsController(AnalyticsService service) {
        this.service = service;
        this.validator = new AnalyticsQueryValidator();
    }

    public Result<AnalyticsOverviewResponse> overview(Request request) {
        Result<DateRange> range = validator.dateRange(request.queryParams("from"), request.queryParams("to"), MAX_RANGE_DAYS);
        if (range.hasErrors()) {
            return Result.error(range.error());
        }
        return service.overview(range.data());
    }

    public Result<AnalyticsLinksResponse> links(Request request) {
        Result<DateRange> range = validator.dateRange(request.queryParams("from"), request.queryParams("to"), MAX_RANGE_DAYS);
        if (range.hasErrors()) {
            return Result.error(range.error());
        }
        Result<Integer> page = validator.page(request.queryParams("page"));
        if (page.hasErrors()) {
            return Result.error(page.error());
        }
        Result<Integer> size = validator.size(request.queryParams("size"));
        if (size.hasErrors()) {
            return Result.error(size.error());
        }
        return service.links(range.data(), request.queryParams("short_code"), page.data(), size.data());
    }

    public Result<AnalyticsBreakdownResponse> breakdown(Request request) {
        Result<DateRange> range = validator.dateRange(request.queryParams("from"), request.queryParams("to"), MAX_RANGE_DAYS);
        if (range.hasErrors()) {
            return Result.error(range.error());
        }
        Result<String> dim = validator.dimension(request.queryParams("dim"));
        if (dim.hasErrors()) {
            return Result.error(dim.error());
        }
        return service.breakdown(range.data(), dim.data());
    }

    public Result<AnalyticsHeatmapResponse> heatmap(Request request) {
        Result<DateRange> range = validator.dateRange(request.queryParams("from"), request.queryParams("to"), MAX_HEATMAP_RANGE_DAYS);
        if (range.hasErrors()) {
            return Result.error(range.error());
        }
        return service.heatmap(range.data());
    }
}
