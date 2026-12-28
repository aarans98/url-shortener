package com.urlshortener.analytics;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AnalyticsReadSettingsTest {

    private static final String DB_URL = "jdbc:postgresql://localhost:5433/analytics?user=a&password=b";

    @Test
    void readsAndTrimsTheUrlAndKeepsAdminCredentials() {
        AnalyticsReadSettings settings = AnalyticsReadSettings.fromMap(Map.of(
                "ANALYTICS_DB_URL", " " + DB_URL + " ",
                "ANALYTICS_ADMIN_USERNAME", "root",
                "ANALYTICS_ADMIN_PASSWORD", "toor"));

        assertThat(settings.dbUrl()).isEqualTo(DB_URL);
        assertThat(settings.adminUsername()).isEqualTo("root");
        assertThat(settings.adminPassword()).isEqualTo("toor");
    }

    @Test
    void rejectsMissingOrBlankUrl() {
        assertThatThrownBy(() -> AnalyticsReadSettings.fromMap(withAdmin(Map.of())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ANALYTICS_DB_URL");
        assertThatThrownBy(() -> AnalyticsReadSettings.fromMap(withAdmin(Map.of("ANALYTICS_DB_URL", "   "))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ANALYTICS_DB_URL");
    }

    @Test
    void rejectsNonPostgresUrls() {
        assertThatThrownBy(() -> AnalyticsReadSettings.fromMap(withAdmin(Map.of("ANALYTICS_DB_URL", "jdbc:h2:mem:x"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ANALYTICS_DB_URL");
    }

    @Test
    void rejectsMissingOrBlankAdminCredentials() {
        assertThatThrownBy(() -> AnalyticsReadSettings.fromMap(Map.of(
                "ANALYTICS_DB_URL", DB_URL,
                "ANALYTICS_ADMIN_PASSWORD", "toor")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ANALYTICS_ADMIN_USERNAME");
        assertThatThrownBy(() -> AnalyticsReadSettings.fromMap(Map.of(
                "ANALYTICS_DB_URL", DB_URL,
                "ANALYTICS_ADMIN_USERNAME", "root",
                "ANALYTICS_ADMIN_PASSWORD", " ")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ANALYTICS_ADMIN_PASSWORD");
    }

    private static Map<String, String> withAdmin(Map<String, String> base) {
        Map<String, String> env = new HashMap<>(Map.of(
                "ANALYTICS_ADMIN_USERNAME", "root",
                "ANALYTICS_ADMIN_PASSWORD", "toor"));
        env.putAll(base);
        return env;
    }
}
