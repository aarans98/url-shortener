package com.urlshortener.instrumentation;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class MetricsRegistryFactoryTest {

    @Test
    void createsAPrometheusRegistryWithCommonTagsAndRuntimeMeters() {
        MetricsRegistryFactory.MetricsRuntime runtime = MetricsRegistryFactory.create();
        try {
            String scrape = runtime.registry().scrape();

            assertThat(scrape)
                    .contains("jvm_memory_used_bytes")
                    .contains("jvm_classes_loaded_classes")
                    .contains("process_uptime_seconds")
                    .contains("application=\"url-shortener-api\"");
        } finally {
            runtime.close();
        }
    }

    @Test
    void closesTheRegistryAndGcListenersIdempotently() {
        MetricsRegistryFactory.MetricsRuntime runtime = MetricsRegistryFactory.create();

        assertThatCode(() -> {
            runtime.close();
            runtime.close();
        }).doesNotThrowAnyException();
    }
}
