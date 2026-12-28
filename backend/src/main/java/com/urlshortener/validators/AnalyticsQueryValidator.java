package com.urlshortener.validators;

import com.urlshortener.model.DateRange;
import com.urlshortener.model.Result;
import com.urlshortener.utils.ErrorUtils;
import spark.utils.StringUtils;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

public final class AnalyticsQueryValidator {

    public static final int MAX_RANGE_DAYS = 90;
    public static final int MAX_HEATMAP_RANGE_DAYS = 30;
    public static final int DEFAULT_PAGE = 1;
    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;

    private static final Pattern DATE_SHAPE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
    private static final Set<String> DIMENSIONS = Set.of("device_type", "os_type", "browser");

    public Result<DateRange> dateRange(String from, String to, int maxDays) {
        Result<LocalDate> start = parseDate(from);
        if (start.hasErrors()) {
            return Result.error(start.error());
        }
        Result<LocalDate> end = parseDate(to);
        if (end.hasErrors()) {
            return Result.error(end.error());
        }
        if (start.data().isAfter(end.data())) {
            return Result.error(ErrorUtils.analyticsDateOrder());
        }
        long inclusiveDays = ChronoUnit.DAYS.between(start.data(), end.data()) + 1;
        if (inclusiveDays > maxDays) {
            return Result.error(ErrorUtils.analyticsDateRangeTooLarge(maxDays));
        }
        return Result.success(new DateRange(start.data(), end.data()));
    }

    public Result<String> dimension(String dim) {
        if (StringUtils.isBlank(dim) || !DIMENSIONS.contains(dim)) {
            return Result.error(ErrorUtils.analyticsDimension());
        }
        return Result.success(dim);
    }

    public Result<Integer> page(String value) {
        Optional<Integer> page = integer(value, DEFAULT_PAGE);
        if (page.isEmpty() || page.get() < 1) {
            return Result.error(ErrorUtils.analyticsPage());
        }
        return Result.success(page.get());
    }

    public Result<Integer> size(String value) {
        Optional<Integer> size = integer(value, DEFAULT_SIZE);
        if (size.isEmpty() || size.get() < 1 || size.get() > MAX_SIZE) {
            return Result.error(ErrorUtils.analyticsSize());
        }
        return Result.success(size.get());
    }

    private static Result<LocalDate> parseDate(String value) {
        if (StringUtils.isBlank(value) || !DATE_SHAPE.matcher(value).matches()) {
            return Result.error(ErrorUtils.analyticsDateFormat());
        }
        try {
            return Result.success(LocalDate.parse(value));
        } catch (DateTimeParseException exception) {
            return Result.error(ErrorUtils.analyticsDateFormat());
        }
    }

    private static Optional<Integer> integer(String value, int defaultValue) {
        if (StringUtils.isBlank(value)) {
            return Optional.of(defaultValue);
        }
        try {
            return Optional.of(Integer.parseInt(value));
        } catch (NumberFormatException exception) {
            return Optional.empty();
        }
    }
}
