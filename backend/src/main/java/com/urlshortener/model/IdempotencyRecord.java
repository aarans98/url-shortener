package com.urlshortener.model;

public record IdempotencyRecord(String requestHash, String shortCode) {
}
