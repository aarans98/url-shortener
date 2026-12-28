package com.urlshortener.factory;

import com.urlshortener.analytics.AnalyticsReadApi;
import com.urlshortener.analytics.AnalyticsReadSettings;
import com.urlshortener.instrumentation.InstrumentationService;
import com.urlshortener.instrumentation.MetricsRegistryFactory;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AnalyticsReadFactoryTest {

    @Test
    void createsPoolWithoutBlockingOnUnreachableDatabase() {
        MetricsRegistryFactory.MetricsRuntime metrics = MetricsRegistryFactory.create();
        AnalyticsReadSettings settings = new AnalyticsReadSettings(
                "jdbc:postgresql://127.0.0.1:1/analytics?user=reader&password=secret", "root", "toor");
        try {
            AnalyticsReadApi api = AnalyticsReadFactory.create(
                    settings, new InstrumentationService(metrics.registry()), metrics);

            assertThat(api.controller()).isNotNull();
            assertThat(api.adminAuthFilter()).isNotNull();
            assertThat(api.dataSource().isClosed()).isFalse();
            api.close();
            assertThat(api.dataSource().isClosed()).isTrue();
        } finally {
            metrics.close();
        }
    }
}
