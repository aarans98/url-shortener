package com.urlshortener.instrumentation;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.search.RequiredSearch;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class InstrumentationServiceTest {

    private final PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
    private final InstrumentationService instrumentation = new InstrumentationService(registry);

    @AfterEach
    void closeRegistry() {
        registry.close();
    }

    @Test
    void incrementsCountersThroughTheLowLevelPrimitives() {
        instrumentation.increment("test.counter", Map.of("tag", "value"));
        instrumentation.increment("test.amount", 3.5, Map.of());

        assertThat(counter("test.counter", "tag", "value").count()).isEqualTo(1.0);
        assertThat(counter("test.amount").count()).isEqualTo(3.5);
    }

    @Test
    void recordsTimersWithPrometheusHistogramBuckets() {
        instrumentation.record("test.timer", Duration.ofMillis(25), Map.of("tag", "value"));

        Timer timer = timer("test.timer", "tag", "value");
        assertThat(timer.count()).isEqualTo(1);
        assertThat(registry.scrape()).contains("test_timer_seconds_bucket");
    }

    @Test
    void recordsAnalyticsApiRequestsAndDurationsByEndpointAndOutcome() {
        instrumentation.analyticsApiCompleted("overview", "ok", Duration.ofMillis(12));
        instrumentation.analyticsApiCompleted("overview", "client_error", Duration.ofMillis(1));

        assertThat(counter("analytics.api.requests", "endpoint", "overview", "outcome", "ok").count())
                .isEqualTo(1.0);
        assertThat(counter("analytics.api.requests", "endpoint", "overview", "outcome", "client_error").count())
                .isEqualTo(1.0);
        assertThat(timer("analytics.api.duration", "endpoint", "overview").count()).isEqualTo(2);
        assertThat(registry.scrape())
                .contains("analytics_api_requests_total")
                .contains("analytics_api_duration_seconds_bucket");
    }

    @Test
    void recordsHttpRequestTotalsAndDurationsWithOutcomes() {
        instrumentation.httpRequestCompleted("GET", "/health", 200, Duration.ofMillis(3));
        instrumentation.httpRequestCompleted("POST", "/v1/generate", 500, Duration.ofMillis(7));

        assertThat(counter(
                "http.server.requests",
                "method", "GET",
                "route", "/health",
                "status", "200",
                "outcome", "success"
        ).count()).isEqualTo(1.0);
        assertThat(counter(
                "http.server.requests",
                "method", "POST",
                "route", "/v1/generate",
                "status", "500",
                "outcome", "failure"
        ).count()).isEqualTo(1.0);
        assertThat(timer(
                "http.server.request.duration",
                "route", "/health",
                "outcome", "success"
        ).count()).isEqualTo(1);
        assertThat(timer(
                "http.server.request.duration",
                "route", "/v1/generate",
                "outcome", "failure"
        ).count()).isEqualTo(1);
    }

    @Test
    void recordsFailureDetailsWithErrorCodeEntityAndReasonTags() {
        instrumentation.httpRequestFailed("POST", "/v1/generate", 400, "900400", "url", "Invalid url format");

        assertThat(counter(
                "http.server.failures",
                "method", "POST",
                "route", "/v1/generate",
                "status", "400",
                "error_code", "900400",
                "entity", "url",
                "reason", "Invalid url format"
        ).count()).isEqualTo(1.0);
    }

    @Test
    void recordsCacheHitsMissesAndLatency() {
        instrumentation.cacheLookup("get", true, Duration.ofMillis(1));
        instrumentation.cacheLookup("get", false, Duration.ofMillis(2));

        assertThat(counter(
                "urlshortener.cache.requests",
                "operation", "get",
                "result", "hit"
        ).count()).isEqualTo(1.0);
        assertThat(counter(
                "urlshortener.cache.requests",
                "operation", "get",
                "result", "miss"
        ).count()).isEqualTo(1.0);
        assertThat(timer(
                "urlshortener.cache.request.duration",
                "operation", "get",
                "result", "hit"
        ).count()).isEqualTo(1);
    }

    @Test
    void recordsCacheAndDatabaseFailuresWithBoundedExceptionTags() {
        instrumentation.cacheFailure("get", new IllegalStateException("redis down"));
        instrumentation.dbFailure("insert", new IllegalArgumentException("bad sql"));
        instrumentation.dbFailure("ping", null);

        assertThat(counter(
                "urlshortener.cache.failures",
                "operation", "get",
                "exception", "IllegalStateException"
        ).count()).isEqualTo(1.0);
        assertThat(counter(
                "urlshortener.db.failures",
                "operation", "insert",
                "exception", "IllegalArgumentException"
        ).count()).isEqualTo(1.0);
        assertThat(counter(
                "urlshortener.db.failures",
                "operation", "ping",
                "exception", "none"
        ).count()).isEqualTo(1.0);
    }

    @Test
    void recordsCleanupResultsAndDeletedRows() {
        instrumentation.cleanupRun(3, false);
        instrumentation.cleanupRun(0, true);
        instrumentation.cleanupRun(0, false);

        assertThat(counter("urlshortener.cleanup.runs", "result", "success").count()).isEqualTo(2.0);
        assertThat(counter("urlshortener.cleanup.runs", "result", "failure").count()).isEqualTo(1.0);
        assertThat(counter("urlshortener.cleanup.deleted").count()).isEqualTo(3.0);
    }

    @Test
    void noopImplementationAcceptsEveryMetricWithoutThrowing() {
        InstrumentationService noop = InstrumentationService.noop();

        assertThatCode(() -> {
            noop.increment("noop.counter", Map.of());
            noop.increment("noop.amount", 2.0, Map.of());
            noop.record("noop.timer", Duration.ofMillis(1), Map.of());
            noop.httpRequestCompleted("GET", "/health", 200, Duration.ofMillis(1));
            noop.httpRequestFailed("GET", "/health", 404, "900404", "route", "Route not found");
            noop.cacheLookup("get", true, Duration.ofMillis(1));
            noop.cacheFailure("get", new IllegalStateException("boom"));
            noop.dbFailure("insert", new IllegalStateException("boom"));
            noop.cleanupRun(1, false);
        }).doesNotThrowAnyException();
    }

    private Counter counter(String name, String... tags) {
        Counter counter = search(name, tags).counter();
        assertThat(counter).as("counter %s with tags %s", name, tags).isNotNull();
        return counter;
    }

    private Timer timer(String name, String... tags) {
        Timer timer = search(name, tags).timer();
        assertThat(timer).as("timer %s with tags %s", name, tags).isNotNull();
        return timer;
    }

    private RequiredSearch search(String name, String... tags) {
        return registry.get(name).tags(tags);
    }
}
