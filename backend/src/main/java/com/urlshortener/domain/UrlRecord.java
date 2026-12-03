package com.urlshortener.domain;

import java.time.Instant;

/**
 * Read model returned by the repository. The database only stores the short
 * code; the fully qualified short URL is derived from configuration.
 */
public record UrlRecord(
        long id,
        String shortCode,
        String actualUrl,
        Instant createdAt,
        Instant expiresAt
) {
}
