package com.urlshortener.instrumentation;

import com.urlshortener.validators.ShortCodeValidator;

public final class HttpRoutes {

    public static final String UNMATCHED = "unmatched";
    public static final String HEALTH = "/health";
    public static final String METRICS = "/metrics";
    public static final String GENERATE = "/v1/generate";
    public static final String CANONICAL_SHORT_URL = "/v1/short-url/:id";
    public static final String ROOT_SHORT_URL = "/:id";
    public static final String ANALYTICS_OVERVIEW = "/v1/analytics/overview";
    public static final String ANALYTICS_LINKS = "/v1/analytics/links";
    public static final String ANALYTICS_BREAKDOWN = "/v1/analytics/breakdown";
    public static final String ANALYTICS_HEATMAP = "/v1/analytics/heatmap";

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
            case ANALYTICS_OVERVIEW -> ANALYTICS_OVERVIEW;
            case ANALYTICS_LINKS -> ANALYTICS_LINKS;
            case ANALYTICS_BREAKDOWN -> ANALYTICS_BREAKDOWN;
            case ANALYTICS_HEATMAP -> ANALYTICS_HEATMAP;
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
