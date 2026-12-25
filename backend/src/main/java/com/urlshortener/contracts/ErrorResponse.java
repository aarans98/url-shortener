package com.urlshortener.contracts;

import java.util.List;

public record ErrorResponse(
        boolean success,
        List<ApiError> errors
) {

    public static ErrorResponse of(String code, String entity, String cause) {
        return new ErrorResponse(false, List.of(new ApiError(code, entity, cause)));
    }
}
