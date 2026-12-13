package com.urlshortener.config;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AppConfigTest {

    @Test
    void appliesDefaultsWhenTheEnvironmentIsEmpty() {
        AppConfig config = AppConfig.fromMap(Map.of());

        assertThat(config.port()).isEqualTo(8080);
        assertThat(config.databaseUrl()).isEqualTo("jdbc:postgresql://localhost:5432/urlshortener");
        assertThat(config.databaseUser()).isEqualTo("urlshortener");
        assertThat(config.databasePassword()).isEqualTo("urlshortener");
        assertThat(config.databasePoolSize()).isEqualTo(10);
        assertThat(config.redisHost()).isEqualTo("localhost");
        assertThat(config.redisPort()).isEqualTo(6379);
        assertThat(config.redisPassword()).isEmpty();
        assertThat(config.redisTimeoutMs()).isEqualTo(250);
        assertThat(config.basicAuthUsername()).isEqualTo("admin");
        assertThat(config.basicAuthPassword()).isEqualTo("admin");
        assertThat(config.publicBaseUrl()).isEqualTo("http://localhost:8080");
        assertThat(config.urlTtlDays()).isEqualTo(30);
        assertThat(config.corsAllowedOrigin()).isEqualTo("http://localhost:3000");
        assertThat(config.cleanupEnabled()).isTrue();
        assertThat(config.cleanupIntervalMinutes()).isEqualTo(60);
        assertThat(config.cleanupBatchSize()).isEqualTo(1_000);
        assertThat(config.shortCodeLength()).isEqualTo(6);
        assertThat(config.shortCodeMaxAttempts()).isEqualTo(5);
        assertThat(config.rateLimitEnabled()).isTrue();
        assertThat(config.rateLimitGenerateRequests()).isEqualTo(30);
        assertThat(config.rateLimitWindowSeconds()).isEqualTo(60);
        assertThat(config.maxRequestBodyBytes()).isEqualTo(8_192);
    }

    @Test
    void parsesEveryValueAndTrimsWhitespace() {
        Map<String, String> environment = new HashMap<>();
        environment.put("PORT", " 9090 ");
        environment.put("DB_URL", " jdbc:h2:mem:test ");
        environment.put("DB_USER", " user ");
        environment.put("DB_PASSWORD", " secret ");
        environment.put("DB_POOL_SIZE", "4");
        environment.put("REDIS_HOST", " redis.internal ");
        environment.put("REDIS_PORT", "6380");
        environment.put("REDIS_PASSWORD", " redis-secret ");
        environment.put("REDIS_TIMEOUT_MS", "900");
        environment.put("BASIC_AUTH_USERNAME", " alice ");
        environment.put("BASIC_AUTH_PASSWORD", " wonderland ");
        environment.put("PUBLIC_BASE_URL", " https://short.example.com/// ");
        environment.put("URL_TTL_DAYS", "7");
        environment.put("CORS_ALLOWED_ORIGIN", " https://app.example.com/// ");
        environment.put("CLEANUP_ENABLED", " false ");
        environment.put("CLEANUP_INTERVAL_MINUTES", "15");
        environment.put("CLEANUP_BATCH_SIZE", "250");
        environment.put("SHORT_CODE_LENGTH", "5");
        environment.put("SHORT_CODE_MAX_ATTEMPTS", "9");

        AppConfig config = AppConfig.fromMap(environment);

        assertThat(config.port()).isEqualTo(9090);
        assertThat(config.databaseUrl()).isEqualTo("jdbc:h2:mem:test");
        assertThat(config.databaseUser()).isEqualTo("user");
        assertThat(config.databasePassword()).isEqualTo("secret");
        assertThat(config.databasePoolSize()).isEqualTo(4);
        assertThat(config.redisHost()).isEqualTo("redis.internal");
        assertThat(config.redisPort()).isEqualTo(6380);
        assertThat(config.redisPassword()).isEqualTo("redis-secret");
        assertThat(config.redisTimeoutMs()).isEqualTo(900);
        assertThat(config.basicAuthUsername()).isEqualTo("alice");
        assertThat(config.basicAuthPassword()).isEqualTo("wonderland");
        assertThat(config.publicBaseUrl()).isEqualTo("https://short.example.com");
        assertThat(config.urlTtlDays()).isEqualTo(7);
        assertThat(config.corsAllowedOrigin()).isEqualTo("https://app.example.com");
        assertThat(config.cleanupEnabled()).isFalse();
        assertThat(config.cleanupIntervalMinutes()).isEqualTo(15);
        assertThat(config.cleanupBatchSize()).isEqualTo(250);
        assertThat(config.shortCodeLength()).isEqualTo(5);
        assertThat(config.shortCodeMaxAttempts()).isEqualTo(9);
    }

    @Test
    void treatsBlankValuesAsUnset() {
        Map<String, String> environment = Map.of(
                "PORT", "   ",
                "DB_URL", "",
                "CLEANUP_ENABLED", "\t"
        );

        AppConfig config = AppConfig.fromMap(environment);

        assertThat(config.port()).isEqualTo(8080);
        assertThat(config.databaseUrl()).isEqualTo("jdbc:postgresql://localhost:5432/urlshortener");
        assertThat(config.cleanupEnabled()).isTrue();
    }

    @Test
    void acceptsAllBooleanSpellings() {
        for (String value : new String[]{"true", "TRUE", "1", "yes", "on"}) {
            assertThat(AppConfig.fromMap(Map.of("CLEANUP_ENABLED", value)).cleanupEnabled())
                    .as("truthy value %s", value)
                    .isTrue();
        }
        for (String value : new String[]{"false", "FALSE", "0", "no", "off"}) {
            assertThat(AppConfig.fromMap(Map.of("CLEANUP_ENABLED", value)).cleanupEnabled())
                    .as("falsy value %s", value)
                    .isFalse();
        }
    }

    @Test
    void treatsNullValuesAsUnset() {
        Map<String, String> environment = new HashMap<>();
        environment.put("PORT", null);
        environment.put("DB_URL", null);
        environment.put("CLEANUP_ENABLED", null);

        AppConfig config = AppConfig.fromMap(environment);

        assertThat(config.port()).isEqualTo(8080);
        assertThat(config.databaseUrl()).isEqualTo("jdbc:postgresql://localhost:5432/urlshortener");
        assertThat(config.cleanupEnabled()).isTrue();
    }

    @Test
    void rejectsInvalidIntegersAndBooleans() {
        assertThatThrownBy(() -> AppConfig.fromMap(Map.of("PORT", "not-a-number")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("PORT")
                .hasMessageContaining("integer");

        assertThatThrownBy(() -> AppConfig.fromMap(Map.of("CLEANUP_ENABLED", "maybe")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("CLEANUP_ENABLED")
                .hasMessageContaining("boolean");
    }

    @Test
    void validatesRanges() {
        Map<String, String> tooSmallPort = Map.of("PORT", "0");
        Map<String, String> tooLargePool = Map.of("DB_POOL_SIZE", "101");
        Map<String, String> tooShortCode = Map.of("SHORT_CODE_LENGTH", "3");
        Map<String, String> tooLongCode = Map.of("SHORT_CODE_LENGTH", "7");
        Map<String, String> tooManyAttempts = Map.of("SHORT_CODE_MAX_ATTEMPTS", "21");

        assertThatThrownBy(() -> AppConfig.fromMap(tooSmallPort))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("PORT")
                .hasMessageContaining("between");
        assertThatThrownBy(() -> AppConfig.fromMap(tooLargePool))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AppConfig.fromMap(tooShortCode))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AppConfig.fromMap(tooLongCode))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AppConfig.fromMap(tooManyAttempts))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsBlankRequiredText() {
        assertThatThrownBy(() -> new AppConfig(
                8080, " ", "user", "pass", 10,
                "localhost", 6379, "", 250,
                "admin", "admin", "http://localhost:8080",
                30, "http://localhost:3000", false, 60, 1_000, 6, 5
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("DB_URL")
                .hasMessageContaining("blank");
    }

    @Test
    void rejectsNullRequiredText() {
        assertThatThrownBy(() -> new AppConfig(
                8080, null, "user", "pass", 10,
                "localhost", 6379, "", 250,
                "admin", "admin", "http://localhost:8080",
                30, "http://localhost:3000", false, 60, 1_000, 6, 5
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("DB_URL")
                .hasMessageContaining("blank");
    }

    @Test
    void rejectsNullEnvironmentMaps() {
        assertThatThrownBy(() -> AppConfig.fromMap(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void readsTheProcessEnvironment() {
        assertThat(AppConfig.fromEnvironment()).isNotNull();
    }
}
