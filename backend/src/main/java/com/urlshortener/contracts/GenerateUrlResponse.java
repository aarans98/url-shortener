package com.urlshortener.contracts;

public record GenerateUrlResponse(
        boolean success,
        ShortUrlData data
) {

    public static GenerateUrlResponse of(String shortUrl) {
        return new GenerateUrlResponse(true, new ShortUrlData(shortUrl));
    }
}
