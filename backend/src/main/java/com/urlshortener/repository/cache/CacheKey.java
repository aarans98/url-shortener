package com.urlshortener.repository.cache;

public final class CacheKey {

    private static final String PREFIX = "url:";

    private CacheKey() {
    }

    public static String forShortCode(String shortCode) {
        return PREFIX + shortCode;
    }
}
