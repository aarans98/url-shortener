package com.urlshortener.factory;

import com.urlshortener.AppConfig;
import com.urlshortener.analytics.AnalyticsPublisher;
import com.urlshortener.analytics.KafkaAnalyticsPublisher;
import com.urlshortener.analytics.NoOpAnalyticsPublisher;
import com.urlshortener.instrumentation.InstrumentationService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AnalyticsFactoryTest {

    @Test
    void disabledAnalyticsUsesNoOpPublisher() {
        AnalyticsPublisher publisher = AnalyticsFactory.create(config(Map.of()), instrumentation(), Clock.systemUTC());

        assertThat(publisher).isInstanceOf(NoOpAnalyticsPublisher.class);
    }

    @Test
    void enabledAnalyticsCreatesKafkaPublisher() {
        AnalyticsPublisher publisher = AnalyticsFactory.create(config(Map.of(
                "ANALYTICS_ENABLED", "true",
                "ANALYTICS_VISITOR_HASH_SECRET", "factory-secret")), instrumentation(), Clock.systemUTC());

        try {
            assertThat(publisher).isInstanceOf(KafkaAnalyticsPublisher.class);
        } finally {
            publisher.close();
        }
    }

    private static AppConfig config(Map<String, String> analyticsEnvironment) {
        Map<String, String> environment = new HashMap<>(analyticsEnvironment);
        environment.put("DB_PASSWORD", "test-db-password");
        environment.put("BASIC_AUTH_USERNAME", "admin");
        environment.put("BASIC_AUTH_PASSWORD", "secret");
        return AppConfig.fromMap(environment);
    }

    private static InstrumentationService instrumentation() {
        return new InstrumentationService(new SimpleMeterRegistry());
    }
}
