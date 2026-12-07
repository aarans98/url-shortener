package com.urlshortener.logging;

import com.urlshortener.metrics.HttpRoutes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import spark.Request;
import spark.Response;

import java.util.UUID;

/**
 * Adds per-request debug context to logs and responses.
 *
 * <p>Uses normalized routes only (never raw paths/short codes) to keep log
 * labels low-cardinality and safe. MDC is cleared after each request because
 * Spark serves requests on a shared Jetty thread pool.</p>
 */
public final class RequestLoggingFilter {

    public static final String REQUEST_ID_HEADER = "X-Request-Id";
    private static final String START_ATTR = RequestLoggingFilter.class.getName() + ".start";
    private static final Logger LOGGER = LoggerFactory.getLogger(RequestLoggingFilter.class);

    public void before(Request request, Response response) {
        String requestId = sanitizeRequestId(request.headers(REQUEST_ID_HEADER));
        if (requestId == null) {
            requestId = UUID.randomUUID().toString();
        }
        request.attribute(START_ATTR, System.nanoTime());
        request.attribute(REQUEST_ID_HEADER, requestId);

        MDC.put("requestId", requestId);
        MDC.put("method", request.requestMethod());
        MDC.put("route", HttpRoutes.normalize(request.pathInfo()));
        MDC.remove("status");
        MDC.remove("latency_ms");

        response.header(REQUEST_ID_HEADER, requestId);
    }

    public void after(Request request, Response response) {
        Object startedAt = request.attribute(START_ATTR);
        long end = System.nanoTime();
        long start = startedAt instanceof Long value ? value : end;
        long latencyMs = Math.max(0, (end - start) / 1_000_000);

        String route = HttpRoutes.normalize(request.pathInfo());
        int status = response.status();
        String requestId = String.valueOf(request.attribute(REQUEST_ID_HEADER));

        MDC.put("requestId", requestId);
        MDC.put("method", request.requestMethod());
        MDC.put("route", route);
        MDC.put("status", Integer.toString(status));
        MDC.put("latency_ms", Long.toString(latencyMs));

        if (status >= 500) {
            LOGGER.error("request completed");
        } else if (status >= 400) {
            LOGGER.warn("request completed");
        } else {
            LOGGER.info("request completed");
        }
    }

    public void clear() {
        MDC.clear();
    }

    static String sanitizeRequestId(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty() || trimmed.length() > 128) {
            return null;
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z')
                    || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9')
                    || c == '-' || c == '_' || c == '.';
            if (!ok) {
                return null;
            }
        }
        return trimmed;
    }
}
