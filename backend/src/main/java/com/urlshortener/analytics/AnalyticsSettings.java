package com.urlshortener.analytics;

import java.util.Map;

import static com.urlshortener.constants.ConfigConstants.ANALYTICS_ENABLED;
import static com.urlshortener.constants.ConfigConstants.ANALYTICS_QUEUE_CAPACITY;
import static com.urlshortener.constants.ConfigConstants.ANALYTICS_VISITOR_HASH_SECRET;

public record AnalyticsSettings(boolean enabled, int queueCapacity, String visitorHashSecret) {

    private static final int MIN_QUEUE_CAPACITY = 1;
    private static final int MAX_QUEUE_CAPACITY = 1_000_000;
    private static final int DEFAULT_QUEUE_CAPACITY = 10_000;

    public AnalyticsSettings {
        if (queueCapacity < MIN_QUEUE_CAPACITY || queueCapacity > MAX_QUEUE_CAPACITY) {
            throw new IllegalArgumentException(
                    "Environment variable " + ANALYTICS_QUEUE_CAPACITY + " must be between "
                            + MIN_QUEUE_CAPACITY + " and " + MAX_QUEUE_CAPACITY);
        }
        if (enabled && (visitorHashSecret == null || visitorHashSecret.isBlank())) {
            throw new IllegalArgumentException(
                    "Environment variable " + ANALYTICS_VISITOR_HASH_SECRET + " must not be blank when "
                            + ANALYTICS_ENABLED + " is true");
        }
    }

    public static AnalyticsSettings fromMap(Map<String, String> environment) {
        return new AnalyticsSettings(
                envBoolean(environment, ANALYTICS_ENABLED, false),
                envInt(environment, ANALYTICS_QUEUE_CAPACITY, DEFAULT_QUEUE_CAPACITY),
                env(environment, ANALYTICS_VISITOR_HASH_SECRET)
        );
    }

    private static String env(Map<String, String> environment, String name) {
        String value = environment.get(name);
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static int envInt(Map<String, String> environment, String name, int defaultValue) {
        String value = environment.get(name);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Environment variable " + name + " must be an integer", exception);
        }
    }

    private static boolean envBoolean(Map<String, String> environment, String name, boolean defaultValue) {
        String value = environment.get(name);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        return switch (value.trim().toLowerCase()) {
            case "true", "1", "yes", "on" -> true;
            case "false", "0", "no", "off" -> false;
            default -> throw new IllegalArgumentException("Environment variable " + name + " must be a boolean");
        };
    }
}
