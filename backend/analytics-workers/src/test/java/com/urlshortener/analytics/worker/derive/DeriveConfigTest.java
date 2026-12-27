package com.urlshortener.analytics.worker.derive;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeriveConfigTest {

    @Test
    void defaultsToHalfPastMidnightUtcAndTwoDayLookback() {
        assertThat(DeriveConfig.fromMap(Map.of()))
                .isEqualTo(new DeriveConfig(LocalTime.of(0, 30), 2));
    }

    @Test
    void readsRunTimeAndLookbackFromEnvironmentMap() {
        DeriveConfig config = DeriveConfig.fromMap(
                Map.of("ANALYTICS_DERIVE_AT_UTC", "01:15", "ANALYTICS_DERIVE_LOOKBACK_DAYS", "5"));

        assertThat(config).isEqualTo(new DeriveConfig(LocalTime.of(1, 15), 5));
    }

    @Test
    void blankValuesFallBackToDefaults() {
        DeriveConfig config = DeriveConfig.fromMap(
                Map.of("ANALYTICS_DERIVE_AT_UTC", "  ", "ANALYTICS_DERIVE_LOOKBACK_DAYS", "  "));

        assertThat(config).isEqualTo(new DeriveConfig(LocalTime.of(0, 30), 2));
    }

    @Test
    void valuesAreTrimmedBeforeParsing() {
        DeriveConfig config = DeriveConfig.fromMap(
                Map.of("ANALYTICS_DERIVE_AT_UTC", " 23:45 ", "ANALYTICS_DERIVE_LOOKBACK_DAYS", " 7 "));

        assertThat(config).isEqualTo(new DeriveConfig(LocalTime.of(23, 45), 7));
    }

    @Test
    void invalidRunTimeIsRejected() {
        assertThatThrownBy(() -> DeriveConfig.fromMap(Map.of("ANALYTICS_DERIVE_AT_UTC", "half past")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("ANALYTICS_DERIVE_AT_UTC must be a time such as 00:30")
                .hasCauseInstanceOf(Exception.class);
    }

    @Test
    void nonIntegerLookbackIsRejected() {
        assertThatThrownBy(() -> DeriveConfig.fromMap(Map.of("ANALYTICS_DERIVE_LOOKBACK_DAYS", "two")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("ANALYTICS_DERIVE_LOOKBACK_DAYS must be an integer")
                .hasCauseInstanceOf(NumberFormatException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "31", "-1"})
    void lookbackOutsideOneToThirtyDaysIsRejected(String days) {
        assertThatThrownBy(() -> DeriveConfig.fromMap(Map.of("ANALYTICS_DERIVE_LOOKBACK_DAYS", days)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("ANALYTICS_DERIVE_LOOKBACK_DAYS must be between 1 and 30");
    }
}
