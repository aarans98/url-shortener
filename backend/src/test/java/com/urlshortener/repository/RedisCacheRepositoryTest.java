package com.urlshortener.repository;

import com.urlshortener.AppConfig;
import com.urlshortener.factory.RedisConnectionFactory;
import com.urlshortener.instrumentation.InstrumentationService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class RedisCacheRepositoryTest {

    @Test
    void recordsFailuresForEveryOperationWhenRedisIsUnavailable() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        RedisCacheRepository cache = new RedisCacheRepository(RedisConnectionFactory.create(config()), new InstrumentationService(registry));

        // A non-positive TTL is ignored before Redis is touched.
        cache.put("url:zero", "https://example.com", Duration.ZERO);

        // Closing the pool makes every later operation fail predictably without
        // requiring a running Redis instance.
        cache.close();

        assertThat(cache.ping()).isFalse();
        assertThat(cache.get("url:test")).isEmpty();
        cache.put("url:test", "https://example.com", Duration.ofMinutes(1));
        cache.delete("url:test");

        assertThat(registry.get("urlshortener.cache.requests").tags("operation", "get", "result", "miss").counter().count())
                .isEqualTo(1.0);
        assertThat(failureCount(registry, "get")).isGreaterThanOrEqualTo(1.0);
        assertThat(failureCount(registry, "put")).isGreaterThanOrEqualTo(1.0);
        assertThat(failureCount(registry, "delete")).isGreaterThanOrEqualTo(1.0);
        assertThat(failureCount(registry, "ping")).isGreaterThanOrEqualTo(1.0);
    }

    @Test
    void operationsDoNotThrowWithNoopInstrumentation() {
        RedisCacheRepository cache = new RedisCacheRepository(RedisConnectionFactory.create(config()), InstrumentationService.noop());

        assertThatCode(() -> {
            cache.get("url:test");
            cache.put("url:test", "https://example.com", Duration.ofMinutes(1));
            cache.delete("url:test");
        }).doesNotThrowAnyException();

        cache.close();
    }

    private static double failureCount(SimpleMeterRegistry registry, String operation) {
        return registry.find("urlshortener.cache.failures")
                .tag("operation", operation)
                .counters()
                .stream()
                .mapToDouble(Counter::count)
                .sum();
    }

    private static AppConfig config() {
        return new AppConfig(
                8080,
                "jdbc:h2:mem:redis-cache",
                "sa",
                "",
                2,
                "127.0.0.1",
                1,
                "",
                100,
                "admin",
                "secret",
                "http://localhost:8080",
                30,
                "http://localhost:3000",
                false,
                60,
                1_000,
                6,
                5
        );
    }
}
