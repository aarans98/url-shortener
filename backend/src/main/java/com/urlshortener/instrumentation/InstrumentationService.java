package com.urlshortener.instrumentation;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import java.time.Duration;
import java.util.Map;
import java.util.Objects;

/**
 * Central entry point for application metrics.
 *
 * <p>All application code emits metrics through this class. It owns the
 * Micrometer {@link MeterRegistry} and exposes small typed helpers so callers
 * do not need to know Micrometer APIs. Tag values must always be bounded:
 * never tag raw paths, short codes, URLs or exception messages.</p>
 */
public final class InstrumentationService {

    public static final String HTTP_REQUESTS = "http.server.requests";
    public static final String HTTP_REQUEST_DURATION = "http.server.request.duration";
    public static final String HTTP_FAILURES = "http.server.failures";

    static final String CACHE_REQUESTS = "urlshortener.cache.requests";
    static final String CACHE_REQUEST_DURATION = "urlshortener.cache.request.duration";
    static final String CACHE_FAILURES = "urlshortener.cache.failures";

    static final String DB_FAILURES = "urlshortener.db.failures";

    static final String CLEANUP_RUNS = "urlshortener.cleanup.runs";
    static final String CLEANUP_DELETED = "urlshortener.cleanup.deleted";

    private final MeterRegistry registry;

    public InstrumentationService(MeterRegistry registry) {
        this.registry = Objects.requireNonNull(registry, "registry");
    }

    /**
     * Returns an isolated in-memory implementation. It keeps existing
     * constructors and tests working without exposing metrics anywhere.
     */
    public static InstrumentationService noop() {
        return new InstrumentationService(new SimpleMeterRegistry());
    }

    /**
     * Low-level counter primitive. All typed helpers delegate here.
     */
    public void increment(String metricName, Map<String, String> tags) {
        increment(metricName, 1.0, tags);
    }

    /**
     * Low-level counter primitive with an explicit amount.
     */
    public void increment(String metricName, double amount, Map<String, String> tags) {
        Counter.builder(metricName)
                .tags(micrometerTags(tags))
                .register(registry)
                .increment(amount);
    }

    /**
     * Low-level timing primitive. Percentile histograms keep Prometheus able to
     * calculate p90/p95/p99 with {@code histogram_quantile()}.
     */
    public void record(String metricName, Duration duration, Map<String, String> tags) {
        Timer.builder(metricName)
                .tags(micrometerTags(tags))
                .publishPercentileHistogram()
                .register(registry)
                .record(duration);
    }

    public void httpRequestCompleted(String method, String route, int status, Duration latency) {
        String outcome = status < 400 ? "success" : "failure";
        increment(HTTP_REQUESTS, Map.of(
                "method", method,
                "route", route,
                "status", Integer.toString(status),
                "outcome", outcome
        ));
        record(HTTP_REQUEST_DURATION, latency, Map.of(
                "method", method,
                "route", route,
                "outcome", outcome
        ));
    }

    public void httpRequestFailed(
            String method,
            String route,
            int status,
            String errorCode,
            String entity,
            String reason
    ) {
        increment(HTTP_FAILURES, Map.of(
                "method", method,
                "route", route,
                "status", Integer.toString(status),
                "error_code", errorCode,
                "entity", entity,
                "reason", reason
        ));
    }

    public void cacheLookup(String operation, boolean hit, Duration latency) {
        String result = hit ? "hit" : "miss";
        increment(CACHE_REQUESTS, Map.of("operation", operation, "result", result));
        record(CACHE_REQUEST_DURATION, latency, Map.of("operation", operation, "result", result));
    }

    public void cacheFailure(String operation, Throwable cause) {
        increment(CACHE_FAILURES, Map.of(
                "operation", operation,
                "exception", exceptionTag(cause)
        ));
    }

    public void dbFailure(String operation, Throwable cause) {
        increment(DB_FAILURES, Map.of(
                "operation", operation,
                "exception", exceptionTag(cause)
        ));
    }

    public void cleanupRun(int deleted, boolean failed) {
        increment(CLEANUP_RUNS, Map.of("result", failed ? "failure" : "success"));
        if (deleted > 0) {
            increment(CLEANUP_DELETED, deleted, Map.of());
        }
    }

    private static String exceptionTag(Throwable cause) {
        return cause == null ? "none" : cause.getClass().getSimpleName();
    }

    private static Iterable<Tag> micrometerTags(Map<String, String> tags) {
        return tags.entrySet().stream()
                .map(entry -> Tag.of(entry.getKey(), entry.getValue()))
                .toList();
    }
}
