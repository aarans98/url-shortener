package com.urlshortener.model;

import java.time.Instant;

public record UrlRecord(
        long id,
        String shortCode,
        String actualUrl,
        Instant createdAt,
        Instant expiresAt
) {
}
