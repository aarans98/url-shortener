package com.urlshortener.instrumentation;

import io.micrometer.core.instrument.binder.jvm.ClassLoaderMetrics;
import io.micrometer.core.instrument.binder.jvm.JvmGcMetrics;
import io.micrometer.core.instrument.binder.jvm.JvmMemoryMetrics;
import io.micrometer.core.instrument.binder.system.ProcessorMetrics;
import io.micrometer.core.instrument.binder.system.UptimeMetrics;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;

public final class MetricsRegistryFactory {

    public static final String APPLICATION_TAG = "url-shortener-api";
    public static final String PROMETHEUS_CONTENT_TYPE = "text/plain; version=0.0.4; charset=utf-8";

    private MetricsRegistryFactory() {
    }

    public static MetricsRuntime create() {
        PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        registry.config().commonTags("application", APPLICATION_TAG);

        JvmGcMetrics jvmGcMetrics = new JvmGcMetrics();
        new JvmMemoryMetrics().bindTo(registry);
        jvmGcMetrics.bindTo(registry);
        new ProcessorMetrics().bindTo(registry);
        new UptimeMetrics().bindTo(registry);
        new ClassLoaderMetrics().bindTo(registry);

        return new MetricsRuntime(registry, jvmGcMetrics);
    }

    public record MetricsRuntime(
            PrometheusMeterRegistry registry,
            JvmGcMetrics jvmGcMetrics
    ) implements AutoCloseable {

        @Override
        public void close() {
            jvmGcMetrics.close();
            registry.close();
        }
    }
}
