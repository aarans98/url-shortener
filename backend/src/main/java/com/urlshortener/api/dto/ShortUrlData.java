package com.urlshortener.api.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record ShortUrlData(
        @JsonProperty("short_url") String shortUrl
) {
}
