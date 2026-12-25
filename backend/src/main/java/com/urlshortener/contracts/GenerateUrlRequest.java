package com.urlshortener.contracts;

import com.google.gson.annotations.SerializedName;

/**
 * Request body for {@code POST /v1/generate}.
 */
public record GenerateUrlRequest(
        String url,
        @SerializedName("custom_code") String customCode,
        @SerializedName("expires_at") Long expiresAt
) {
    public GenerateUrlRequest(String url) {
        this(url, null, null);
    }
}
