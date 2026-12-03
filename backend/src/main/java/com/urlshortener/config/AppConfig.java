package com.urlshortener.config;

/**
 * Immutable runtime configuration, resolved from environment variables once at
 * application start. Keeping configuration in one place makes the wiring in
 * {@code ServerFactory} explicit and easy to test.
 */
public record AppConfig(
        int port,
        String databaseUrl,
        String databaseUser,
        String databasePassword,
        int databasePoolSize,
        String redisHost,
        int redisPort,
        String redisPassword,
        int redisTimeoutMs,
        String basicAuthUsername,
        String basicAuthPassword,
        String publicBaseUrl,
        int urlTtlDays,
        String corsAllowedOrigin,
        boolean cleanupEnabled,
        int cleanupIntervalMinutes,
        int cleanupBatchSize,
        int shortCodeLength,
        int shortCodeMaxAttempts
) {

    public AppConfig {
        requireRange("PORT", port, 1, 65_535);
        requireText("DB_URL", databaseUrl);
        requireText("DB_USER", databaseUser);
        requireText("REDIS_HOST", redisHost);
        requireText("BASIC_AUTH_USERNAME", basicAuthUsername);
        requireText("BASIC_AUTH_PASSWORD", basicAuthPassword);
        requireText("PUBLIC_BASE_URL", publicBaseUrl);
        requireText("CORS_ALLOWED_ORIGIN", corsAllowedOrigin);
        requireRange("DB_POOL_SIZE", databasePoolSize, 1, 100);
        requireRange("REDIS_PORT", redisPort, 1, 65_535);
        requireRange("REDIS_TIMEOUT_MS", redisTimeoutMs, 100, 60_000);
        requireRange("URL_TTL_DAYS", urlTtlDays, 1, 3_650);
        requireRange("CLEANUP_INTERVAL_MINUTES", cleanupIntervalMinutes, 1, 10_080);
        requireRange("CLEANUP_BATCH_SIZE", cleanupBatchSize, 1, 100_000);
        requireRange("SHORT_CODE_LENGTH", shortCodeLength, 4, 6);
        requireRange("SHORT_CODE_MAX_ATTEMPTS", shortCodeMaxAttempts, 1, 20);
        publicBaseUrl = stripTrailingSlash(publicBaseUrl);
        corsAllowedOrigin = stripTrailingSlash(corsAllowedOrigin);
    }

    public static AppConfig fromEnvironment() {
        return new AppConfig(
                envInt("PORT", 8080),
                env("DB_URL", "jdbc:postgresql://localhost:5432/urlshortener"),
                env("DB_USER", "urlshortener"),
                env("DB_PASSWORD", "urlshortener"),
                envInt("DB_POOL_SIZE", 10),
                env("REDIS_HOST", "localhost"),
                envInt("REDIS_PORT", 6379),
                env("REDIS_PASSWORD", ""),
                envInt("REDIS_TIMEOUT_MS", 250),
                env("BASIC_AUTH_USERNAME", "admin"),
                env("BASIC_AUTH_PASSWORD", "admin"),
                env("PUBLIC_BASE_URL", "http://localhost:8080"),
                envInt("URL_TTL_DAYS", 30),
                env("CORS_ALLOWED_ORIGIN", "http://localhost:3000"),
                envBoolean("CLEANUP_ENABLED", true),
                envInt("CLEANUP_INTERVAL_MINUTES", 60),
                envInt("CLEANUP_BATCH_SIZE", 1_000),
                envInt("SHORT_CODE_LENGTH", 6),
                envInt("SHORT_CODE_MAX_ATTEMPTS", 5)
        );
    }

    private static String env(String name, String defaultValue) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }

    private static int envInt(String name, int defaultValue) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Environment variable " + name + " must be an integer", exception);
        }
    }

    private static boolean envBoolean(String name, boolean defaultValue) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        return switch (value.trim().toLowerCase()) {
            case "true", "1", "yes", "on" -> true;
            case "false", "0", "no", "off" -> false;
            default -> throw new IllegalArgumentException("Environment variable " + name + " must be a boolean");
        };
    }

    private static void requireText(String name, String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Environment variable " + name + " must not be blank");
        }
    }

    private static void requireRange(String name, int value, int minimum, int maximum) {
        if (value < minimum || value > maximum) {
            throw new IllegalArgumentException(
                    "Environment variable " + name + " must be between " + minimum + " and " + maximum
            );
        }
    }

    private static String stripTrailingSlash(String value) {
        String result = value.trim();
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }
}
