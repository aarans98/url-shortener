package com.urlshortener.api.dto;

/**
 * Request body for {@code POST /v1/generate}.
 */
public record GenerateUrlRequest(String url) {
}
