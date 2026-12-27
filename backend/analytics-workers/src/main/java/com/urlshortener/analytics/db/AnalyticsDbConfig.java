package com.urlshortener.analytics.db;

import java.util.Map;

public record AnalyticsDbConfig(String url, int rawRetentionDays) {

    private static final int DEFAULT_RAW_RETENTION_DAYS = 90;

    public AnalyticsDbConfig {
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("ANALYTICS_DB_URL is required");
        }
        if (rawRetentionDays < 1) {
            throw new IllegalArgumentException("ANALYTICS_RAW_RETENTION_DAYS must be at least 1");
        }
    }

    public static AnalyticsDbConfig fromMap(Map<String, String> env) {
        return new AnalyticsDbConfig(env.get("ANALYTICS_DB_URL"), retentionDays(env.get("ANALYTICS_RAW_RETENTION_DAYS")));
    }

    private static int retentionDays(String value) {
        if (value == null || value.isBlank()) {
            return DEFAULT_RAW_RETENTION_DAYS;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("ANALYTICS_RAW_RETENTION_DAYS must be an integer", exception);
        }
    }
}
