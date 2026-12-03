package com.urlshortener.repository.cache;

public final class CacheKey {

    private static final String PREFIX = "url:";

    private CacheKey() {
    }

    /**
     * Redis key format: {@code url:{short_code}} with the destination URL as the
     * value. The prefix leaves room for future key families (analytics, locks).
     */
    public static String forShortCode(String shortCode) {
        return PREFIX + shortCode;
    }
}
