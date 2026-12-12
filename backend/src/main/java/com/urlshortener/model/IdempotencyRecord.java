package com.urlshortener.model;

/**
 * Stored result of a {@code POST /v1/generate} request that carried an
 * {@code Idempotency-Key}. The hash identifies the request payload so a reused
 * key with a different payload can be rejected.
 */
public record IdempotencyRecord(String requestHash, String shortCode) {
}
