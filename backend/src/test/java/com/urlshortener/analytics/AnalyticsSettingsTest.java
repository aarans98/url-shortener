package com.urlshortener.analytics;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AnalyticsSettingsTest {

    @Test
    void appliesDisabledDefaults() {
        assertThat(AnalyticsSettings.fromMap(Map.of())).isEqualTo(new AnalyticsSettings(false, 10_000, null));
    }

    @Test
    void readsAndTrimsEnabledSettings() {
        AnalyticsSettings settings = AnalyticsSettings.fromMap(Map.of(
                "ANALYTICS_ENABLED", " TRUE ",
                "ANALYTICS_QUEUE_CAPACITY", " 500 ",
                "ANALYTICS_VISITOR_HASH_SECRET", " secret-value "));

        assertThat(settings).isEqualTo(new AnalyticsSettings(true, 500, "secret-value"));
    }

    @Test
    void acceptsCommonBooleanSpellings() {
        for (String value : List.of("true", "1", "yes", "on")) {
            assertThat(AnalyticsSettings.fromMap(Map.of(
                    "ANALYTICS_ENABLED", value,
                    "ANALYTICS_VISITOR_HASH_SECRET", "secret")).enabled()).isTrue();
        }
        for (String value : List.of("false", "0", "no", "off")) {
            assertThat(AnalyticsSettings.fromMap(Map.of("ANALYTICS_ENABLED", value)).enabled()).isFalse();
        }
    }

    @Test
    void treatsBlankIntegerAndBooleanAsUnset() {
        AnalyticsSettings settings = AnalyticsSettings.fromMap(Map.of(
                "ANALYTICS_ENABLED", " ",
                "ANALYTICS_QUEUE_CAPACITY", " "));

        assertThat(settings).isEqualTo(new AnalyticsSettings(false, 10_000, null));
    }

    @Test
    void requiresSecretWhenEnabled() {
        assertThatThrownBy(() -> AnalyticsSettings.fromMap(Map.of("ANALYTICS_ENABLED", "true")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ANALYTICS_VISITOR_HASH_SECRET");
        assertThatThrownBy(() -> AnalyticsSettings.fromMap(Map.of(
                "ANALYTICS_ENABLED", "true",
                "ANALYTICS_VISITOR_HASH_SECRET", "   ")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ANALYTICS_VISITOR_HASH_SECRET");
    }

    @Test
    void rejectsQueueCapacityOutsideBounds() {
        assertInvalid("ANALYTICS_QUEUE_CAPACITY", "0");
        assertInvalid("ANALYTICS_QUEUE_CAPACITY", "1000001");
    }

    @Test
    void rejectsNonIntegerQueueCapacity() {
        assertInvalid("ANALYTICS_QUEUE_CAPACITY", "ten");
    }

    @Test
    void rejectsUnknownBooleanSpelling() {
        assertInvalid("ANALYTICS_ENABLED", "maybe");
    }

    private static void assertInvalid(String key, String value) {
        assertThatThrownBy(() -> AnalyticsSettings.fromMap(Map.of(key, value)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(key);
    }
}
