package com.urlshortener.interceptors;

import com.urlshortener.AppConfig;
import com.urlshortener.instrumentation.HttpRoutes;
import com.urlshortener.instrumentation.InstrumentationService;
import com.urlshortener.exception.ApiException;
import com.urlshortener.utils.ErrorUtils;
import com.urlshortener.utils.ErrorWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import spark.Filter;
import spark.HaltException;
import spark.Request;
import spark.Response;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static spark.Spark.halt;

/**
 * Simple per-instance fixed-window rate limiter for write endpoints.
 *
 * <p>Configured by environment variables (no dashboard). This protects a single API
 * instance; multi-replica deployments should use a shared limiter (for example Redis).</p>
 */
public final class RateLimitFilter implements Filter {

    private static final Logger LOGGER = LoggerFactory.getLogger(RateLimitFilter.class);

    private final boolean enabled;
    private final int maxRequests;
    private final long windowMillis;
    private final InstrumentationService instrumentation;
    private final Clock clock;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public RateLimitFilter(AppConfig config, InstrumentationService instrumentation) {
        this(config.rateLimitEnabled(), config.rateLimitGenerateRequests(), config.rateLimitWindowSeconds(), instrumentation, Clock.systemUTC());
    }

    RateLimitFilter(boolean enabled, int maxRequests, int windowSeconds, InstrumentationService instrumentation, Clock clock) {
        this.enabled = enabled;
        this.maxRequests = maxRequests;
        this.windowMillis = windowSeconds * 1000L;
        this.instrumentation = instrumentation;
        this.clock = clock;
    }

    @Override
    public void handle(Request request, Response response) {
        if (!enabled || "OPTIONS".equalsIgnoreCase(request.requestMethod())) {
            return;
        }

        long now = clock.millis();
        String key = key(request);
        Window window = currentWindow(key, now);
        int count = window.count.incrementAndGet();
        long resetInSeconds = secondsUntilReset(window, now);

        response.header("X-RateLimit-Limit", String.valueOf(maxRequests));
        response.header("X-RateLimit-Remaining", String.valueOf(Math.max(0, maxRequests - count)));
        response.header("X-RateLimit-Reset", String.valueOf(resetInSeconds));

        if (count > maxRequests) {
            throw rateLimitExceeded(request, response, key, resetInSeconds);
        }
    }

    private HaltException rateLimitExceeded(Request request, Response response, String key, long resetInSeconds) {
        ApiException error = ErrorUtils.rateLimitExceeded();
        LOGGER.warn("Rate limit exceeded route={} key={}", HttpRoutes.normalize(request.pathInfo()), safeKey(key));
        instrumentation.httpRequestFailed(
                request.requestMethod(),
                HttpRoutes.normalize(request.pathInfo()),
                error.status(),
                error.code(),
                error.entity(),
                error.reason()
        );
        response.type("application/json");
        response.header("Retry-After", String.valueOf(resetInSeconds));
        return halt(error.status(), ErrorWriter.body(error));
    }

    // Visible for tests/maintenance; keeps map bounded for long-running instances.
    void cleanupExpired() {
        long now = clock.millis();
        windows.entrySet().removeIf(entry -> entry.getValue().hasExpired(now, windowMillis * 2));
    }

    /** Returns this key's live window, starting a fresh one when the previous window has elapsed. */
    private Window currentWindow(String key, long now) {
        return windows.compute(key, (k, existing) ->
                existing == null || existing.hasExpired(now, windowMillis) ? new Window(now) : existing);
    }

    /** Whole seconds until the window resets, rounded up so clients never receive 0. */
    private long secondsUntilReset(Window window, long now) {
        long remainingMillis = window.windowStartMs + windowMillis - now;
        return Math.max(1, (remainingMillis + 999) / 1000);
    }

    private String key(Request request) {
        String user = username(request.headers("Authorization"));
        String ip = request.ip() == null ? "unknown" : request.ip();
        return user + "|" + ip;
    }

    private static String username(String authorization) {
        if (authorization == null || !authorization.regionMatches(true, 0, "Basic ", 0, 6)) {
            return "anonymous";
        }
        try {
            String decoded = new String(Base64.getDecoder().decode(authorization.substring(6).trim()), StandardCharsets.UTF_8);
            int idx = decoded.indexOf(':');
            return idx >= 0 ? decoded.substring(0, idx) : "anonymous";
        } catch (IllegalArgumentException e) {
            return "anonymous";
        }
    }

    private static String safeKey(String key) {
        // avoid logging raw ip+username in a noisy way; keep it coarse
        int sep = key.indexOf('|');
        String user = sep >= 0 ? key.substring(0, sep) : "anonymous";
        return "user=" + (user.isBlank() ? "anonymous" : user);
    }

    private static final class Window {
        private final long windowStartMs;
        private final AtomicInteger count = new AtomicInteger(0);

        private Window(long windowStartMs) {
            this.windowStartMs = windowStartMs;
        }

        private boolean hasExpired(long now, long ttlMillis) {
            return now - windowStartMs >= ttlMillis;
        }
    }
}
