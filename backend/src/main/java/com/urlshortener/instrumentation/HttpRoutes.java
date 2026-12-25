package com.urlshortener.instrumentation;

import com.urlshortener.validators.ShortCodeValidator;

/**
 * Maps raw request paths to a small, bounded set of route tags.
 *
 * <p>Spark does not expose the matched route template to filters, so raw paths
 * must be normalized before they become a metric tag. Otherwise every short
 * code would create a new time series.</p>
 */
public final class HttpRoutes {

    public static final String UNMATCHED = "unmatched";
    public static final String HEALTH = "/health";
    public static final String METRICS = "/metrics";
    public static final String GENERATE = "/v1/generate";
    public static final String CANONICAL_SHORT_URL = "/v1/short-url/:id";
    public static final String ROOT_SHORT_URL = "/:id";

    private static final String CANONICAL_SHORT_URL_PREFIX = "/v1/short-url/";

    private HttpRoutes() {
    }

    public static String normalize(String path) {
        if (path == null || path.isEmpty() || path.charAt(0) != '/') {
            return UNMATCHED;
        }

        String normalized = stripTrailingSlash(path);
        return switch (normalized) {
            case HEALTH -> HEALTH;
            case METRICS -> METRICS;
            case GENERATE -> GENERATE;
            default -> normalizeDynamic(normalized);
        };
    }

    private static String normalizeDynamic(String path) {
        if (path.startsWith(CANONICAL_SHORT_URL_PREFIX)) {
            String shortCode = path.substring(CANONICAL_SHORT_URL_PREFIX.length());
            return ShortCodeValidator.isValid(shortCode) ? CANONICAL_SHORT_URL : UNMATCHED;
        }

        if (path.indexOf('/', 1) < 0 && ShortCodeValidator.isValid(path.substring(1))) {
            return ROOT_SHORT_URL;
        }

        return UNMATCHED;
    }

    private static String stripTrailingSlash(String path) {
        if (path.length() > 1 && path.endsWith("/")) {
            return path.substring(0, path.length() - 1);
        }
        return path;
    }
}
