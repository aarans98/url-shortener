package com.urlshortener.interceptors;

import com.urlshortener.instrumentation.HttpRoutes;
import com.urlshortener.instrumentation.InstrumentationService;
import spark.Request;
import spark.Response;

import java.time.Duration;

/**
 * Records one HTTP request counter and one latency timer per completed request.
 *
 * <p>Registered as Spark {@code before}/{@code after} filters by
 * {@code Server}. The {@code after} filter observes the final status, including
 * responses written by the exception mappers and {@code halt()}.</p>
 */
public final class HttpMetricsFilter {

    private static final String START_TIME_ATTRIBUTE = HttpMetricsFilter.class.getName() + ".start";

    private final InstrumentationService instrumentation;

    public HttpMetricsFilter(InstrumentationService instrumentation) {
        this.instrumentation = instrumentation;
    }

    public void before(Request request, Response response) {
        request.attribute(START_TIME_ATTRIBUTE, System.nanoTime());
    }

    public void after(Request request, Response response) {
        Object startedAt = request.attribute(START_TIME_ATTRIBUTE);
        long end = System.nanoTime();
        long start = startedAt instanceof Long value ? value : end;
        Duration latency = Duration.ofNanos(Math.max(0, end - start));

        instrumentation.httpRequestCompleted(
                request.requestMethod(),
                HttpRoutes.normalize(request.pathInfo()),
                response.status(),
                latency
        );
    }
}
