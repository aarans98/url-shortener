package com.urlshortener.contracts;

public record ApiError(
        String code,
        String entity,
        String cause
) {
}
