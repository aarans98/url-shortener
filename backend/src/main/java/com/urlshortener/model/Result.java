package com.urlshortener.model;

import com.urlshortener.exception.ApiException;

public record Result<T>(T data, ApiException error) {

    public static <T> Result<T> success(T data) {
        return new Result<>(data, null);
    }

    public static <T> Result<T> error(ApiException error) {
        return new Result<>(null, error);
    }

    public boolean hasErrors() {
        return error != null;
    }
}
