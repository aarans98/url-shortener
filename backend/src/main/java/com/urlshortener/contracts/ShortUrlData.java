package com.urlshortener.contracts;

import com.google.gson.annotations.SerializedName;

public record ShortUrlData(
        @SerializedName("short_url") String shortUrl
) {
}
