package com.urlshortener.validators;

import com.urlshortener.model.DateRange;
import com.urlshortener.model.Result;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class AnalyticsQueryValidatorTest {

    private final AnalyticsQueryValidator validator = new AnalyticsQueryValidator();

    @Test
    void allowsRangesUpToTheCapAndRejectsOneDayMore() {
        assertThat(validator.dateRange("2026-01-01", "2026-03-31", 90).data())
                .isEqualTo(new DateRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 3, 31)));
        assertRejected(validator.dateRange("2026-01-01", "2026-04-01", 90),
                "date_range", "Date range exceeds 90 days");
    }

    @Test
    void appliesTheHeatmapCapOfThirtyDays() {
        assertThat(validator.dateRange("2026-01-01", "2026-01-30", 30).data())
                .isEqualTo(new DateRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 30)));
        assertRejected(validator.dateRange("2026-01-01", "2026-01-31", 30),
                "date_range", "Date range exceeds 30 days");
    }

    @Test
    void allowsASingleDayRange() {
        assertThat(validator.dateRange("2026-12-28", "2026-12-28", 90).data())
                .isEqualTo(new DateRange(LocalDate.of(2026, 12, 28), LocalDate.of(2026, 12, 28)));
    }

    @Test
    void rejectsReversedRanges() {
        assertRejected(validator.dateRange("2026-02-01", "2026-01-31", 90),
                "date_range", "from must not be after to");
    }

    @Test
    void rejectsMissingAndMalformedDates() {
        assertRejected(validator.dateRange(null, "2026-01-31", 90),
                "date_range", "Date must be YYYY-MM-DD");
        assertRejected(validator.dateRange("2026-01-01", null, 90),
                "date_range", "Date must be YYYY-MM-DD");
        assertRejected(validator.dateRange("2026-1-1", "2026-01-31", 90),
                "date_range", "Date must be YYYY-MM-DD");
        assertRejected(validator.dateRange("2026-01-01", "not-a-date", 90),
                "date_range", "Date must be YYYY-MM-DD");
        assertRejected(validator.dateRange("2026-02-30", "2026-03-01", 90),
                "date_range", "Date must be YYYY-MM-DD");
    }

    @Test
    void requiresAKnownDimension() {
        assertThat(validator.dimension("device_type").data()).isEqualTo("device_type");
        assertThat(validator.dimension("os_type").data()).isEqualTo("os_type");
        assertThat(validator.dimension("browser").data()).isEqualTo("browser");
        assertRejected(validator.dimension(null), "dim",
                "Dimension must be device_type, os_type, or browser");
        assertRejected(validator.dimension("  "), "dim",
                "Dimension must be device_type, os_type, or browser");
        assertRejected(validator.dimension("country"), "dim",
                "Dimension must be device_type, os_type, or browser");
    }

    @Test
    void defaultsPageToOneAndAcceptsPositiveIntegers() {
        assertThat(validator.page(null).data()).isEqualTo(1);
        assertThat(validator.page(" ").data()).isEqualTo(1);
        assertThat(validator.page("2").data()).isEqualTo(2);
    }

    @Test
    void rejectsPageZeroNonIntegersAndOverflow() {
        assertRejected(validator.page("0"), "page", "Page must be an integer of at least 1");
        assertRejected(validator.page("-3"), "page", "Page must be an integer of at least 1");
        assertRejected(validator.page("two"), "page", "Page must be an integer of at least 1");
        assertRejected(validator.page("99999999999"), "page", "Page must be an integer of at least 1");
    }

    @Test
    void defaultsSizeToTwentyAndAcceptsOneThroughOneHundred() {
        assertThat(validator.size(null).data()).isEqualTo(20);
        assertThat(validator.size("").data()).isEqualTo(20);
        assertThat(validator.size("1").data()).isEqualTo(1);
        assertThat(validator.size("100").data()).isEqualTo(100);
    }

    @Test
    void rejectsSizeZeroAboveMaxAndNonIntegers() {
        assertRejected(validator.size("0"), "size", "Size must be an integer from 1 to 100");
        assertRejected(validator.size("101"), "size", "Size must be an integer from 1 to 100");
        assertRejected(validator.size("ten"), "size", "Size must be an integer from 1 to 100");
    }

    private static void assertRejected(Result<?> result, String entity, String reason) {
        assertThat(result.hasErrors()).isTrue();
        assertThat(result.error().status()).isEqualTo(400);
        assertThat(result.error().code()).isEqualTo("900400");
        assertThat(result.error().entity()).isEqualTo(entity);
        assertThat(result.error().reason()).isEqualTo(reason);
    }
}
