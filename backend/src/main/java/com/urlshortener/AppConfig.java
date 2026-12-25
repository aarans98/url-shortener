package com.urlshortener;

import java.util.List;
import java.util.Map;
import java.util.Objects;

import static com.urlshortener.constants.ConfigConstants.*;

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
        int shortCodeMaxAttempts,
        boolean rateLimitEnabled,
        int rateLimitGenerateRequests,
        int rateLimitWindowSeconds,
        int maxRequestBodyBytes
) {

    private static final List<String> REQUIRED_KEYS = List.of(DB_PASSWORD, BASIC_AUTH_USERNAME, BASIC_AUTH_PASSWORD);

    public AppConfig {
        requireRange(PORT, port, 1, 65_535);
        requireText(DB_URL, databaseUrl);
        requireText(DB_USER, databaseUser);
        requireText(REDIS_HOST, redisHost);
        requireText(BASIC_AUTH_USERNAME, basicAuthUsername);
        requireText(BASIC_AUTH_PASSWORD, basicAuthPassword);
        requireText(PUBLIC_BASE_URL, publicBaseUrl);
        requireText(CORS_ALLOWED_ORIGIN, corsAllowedOrigin);
        requireRange(DB_POOL_SIZE, databasePoolSize, 1, 100);
        requireRange(REDIS_PORT, redisPort, 1, 65_535);
        requireRange(REDIS_TIMEOUT_MS, redisTimeoutMs, 100, 60_000);
        requireRange(URL_TTL_DAYS, urlTtlDays, 1, 3_650);
        requireRange(CLEANUP_INTERVAL_MINUTES, cleanupIntervalMinutes, 1, 10_080);
        requireRange(CLEANUP_BATCH_SIZE, cleanupBatchSize, 1, 100_000);
        requireRange(SHORT_CODE_LENGTH, shortCodeLength, 4, 6);
        requireRange(SHORT_CODE_MAX_ATTEMPTS, shortCodeMaxAttempts, 1, 20);
        requireRange(RATE_LIMIT_GENERATE_REQUESTS, rateLimitGenerateRequests, 1, 10_000);
        requireRange(RATE_LIMIT_WINDOW_SECONDS, rateLimitWindowSeconds, 1, 86_400);
        requireRange(MAX_REQUEST_BODY_BYTES, maxRequestBodyBytes, 256, 1_048_576);
        publicBaseUrl = stripTrailingSlash(publicBaseUrl);
        corsAllowedOrigin = stripTrailingSlash(corsAllowedOrigin);
    }

    /**
     * Backward-compatible constructor for existing call sites/tests before rate limiting/body limit fields existed.
     */
    public AppConfig(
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
        this(port, databaseUrl, databaseUser, databasePassword, databasePoolSize, redisHost, redisPort, redisPassword,
                redisTimeoutMs, basicAuthUsername, basicAuthPassword, publicBaseUrl, urlTtlDays, corsAllowedOrigin,
                cleanupEnabled, cleanupIntervalMinutes, cleanupBatchSize, shortCodeLength, shortCodeMaxAttempts,
                true, 30, 60, 8_192);
    }

    public static AppConfig fromEnvironment() {
        return fromMap(System.getenv());
    }

    /**
     * Builds the configuration from an arbitrary environment map. Production
     * calls {@link #fromEnvironment()}; tests use this overload to exercise the
     * parsing and validation rules without mutating process-wide state.
     */
    public static AppConfig fromMap(Map<String, String> environment) {
        Objects.requireNonNull(environment, "environment");
        requireKeys(environment);
        return new AppConfig(
                envInt(environment, PORT, 8080),
                env(environment, DB_URL, "jdbc:postgresql://localhost:5432/urlshortener"),
                env(environment, DB_USER, "urlshortener"),
                env(environment, DB_PASSWORD, null),
                envInt(environment, DB_POOL_SIZE, 10),
                env(environment, REDIS_HOST, "localhost"),
                envInt(environment, REDIS_PORT, 6379),
                env(environment, REDIS_PASSWORD, ""),
                envInt(environment, REDIS_TIMEOUT_MS, 250),
                env(environment, BASIC_AUTH_USERNAME, null),
                env(environment, BASIC_AUTH_PASSWORD, null),
                env(environment, PUBLIC_BASE_URL, "http://localhost:8080"),
                envInt(environment, URL_TTL_DAYS, 30),
                env(environment, CORS_ALLOWED_ORIGIN, "http://localhost:3000"),
                envBoolean(environment, CLEANUP_ENABLED, true),
                envInt(environment, CLEANUP_INTERVAL_MINUTES, 60),
                envInt(environment, CLEANUP_BATCH_SIZE, 1_000),
                envInt(environment, SHORT_CODE_LENGTH, 6),
                envInt(environment, SHORT_CODE_MAX_ATTEMPTS, 5),
                envBoolean(environment, RATE_LIMIT_ENABLED, true),
                envInt(environment, RATE_LIMIT_GENERATE_REQUESTS, 30),
                envInt(environment, RATE_LIMIT_WINDOW_SECONDS, 60),
                envInt(environment, MAX_REQUEST_BODY_BYTES, 8_192)
        );
    }

    private static void requireKeys(Map<String, String> environment) {
        List<String> missing = REQUIRED_KEYS.stream()
                .filter(key -> isBlank(environment.get(key)))
                .toList();
        if (!missing.isEmpty()) {
            throw new IllegalStateException("Missing required env vars: " + missing);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String env(Map<String, String> environment, String name, String defaultValue) {
        String value = environment.get(name);
        return value == null || value.isBlank() ? defaultValue : value.trim();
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
