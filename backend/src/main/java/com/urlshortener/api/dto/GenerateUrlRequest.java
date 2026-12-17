package com.urlshortener.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Request body for {@code POST /v1/generate}.
 */
public record GenerateUrlRequest(
        String url,
        @JsonProperty("custom_code") String customCode,
        @JsonProperty("expires_at") Long expiresAt
) {
    public GenerateUrlRequest(String url) {
        this(url, null, null);
    }
}
