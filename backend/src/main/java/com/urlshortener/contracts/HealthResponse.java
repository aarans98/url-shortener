package com.urlshortener.contracts;

public record HealthResponse(
        String status,
        String database,
        String cache
) {
}
