package com.urlshortener.analytics.db;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AnalyticsDbConfigTest {

    private static final String URL = "jdbc:postgresql://localhost:5432/analytics";

    @Test
    void readsUrlAndRetentionFromEnvironmentMap() {
        AnalyticsDbConfig config = AnalyticsDbConfig.fromMap(
                Map.of("ANALYTICS_DB_URL", URL, "ANALYTICS_RAW_RETENTION_DAYS", "30"));

        assertThat(config).isEqualTo(new AnalyticsDbConfig(URL, 30));
    }

    @Test
    void retentionDefaultsToNinetyDaysWhenUnset() {
        AnalyticsDbConfig config = AnalyticsDbConfig.fromMap(Map.of("ANALYTICS_DB_URL", URL));

        assertThat(config.rawRetentionDays()).isEqualTo(90);
    }

    @Test
    void retentionDefaultsToNinetyDaysWhenBlank() {
        AnalyticsDbConfig config = AnalyticsDbConfig.fromMap(
                Map.of("ANALYTICS_DB_URL", URL, "ANALYTICS_RAW_RETENTION_DAYS", "   "));

        assertThat(config.rawRetentionDays()).isEqualTo(90);
    }

    @Test
    void retentionValueIsTrimmedBeforeParsing() {
        AnalyticsDbConfig config = AnalyticsDbConfig.fromMap(
                Map.of("ANALYTICS_DB_URL", URL, "ANALYTICS_RAW_RETENTION_DAYS", " 7 "));

        assertThat(config.rawRetentionDays()).isEqualTo(7);
    }

    @Test
    void missingUrlIsRejected() {
        assertThatThrownBy(() -> AnalyticsDbConfig.fromMap(Map.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("ANALYTICS_DB_URL is required");
    }

    @Test
    void blankUrlIsRejected() {
        assertThatThrownBy(() -> AnalyticsDbConfig.fromMap(Map.of("ANALYTICS_DB_URL", "  ")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("ANALYTICS_DB_URL is required");
    }

    @Test
    void nonIntegerRetentionIsRejected() {
        assertThatThrownBy(() -> AnalyticsDbConfig.fromMap(
                Map.of("ANALYTICS_DB_URL", URL, "ANALYTICS_RAW_RETENTION_DAYS", "ninety")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("ANALYTICS_RAW_RETENTION_DAYS must be an integer")
                .hasCauseInstanceOf(NumberFormatException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-3"})
    void retentionBelowOneDayIsRejected(String days) {
        assertThatThrownBy(() -> AnalyticsDbConfig.fromMap(
                Map.of("ANALYTICS_DB_URL", URL, "ANALYTICS_RAW_RETENTION_DAYS", days)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("ANALYTICS_RAW_RETENTION_DAYS must be at least 1");
    }
}
