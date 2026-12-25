package com.urlshortener.utils;

import com.urlshortener.contracts.ErrorResponse;
import com.urlshortener.exception.ApiException;
import spark.Response;

import static com.urlshortener.constants.CommonConstant.CONTENT_TYPE_JSON;

/**
 * Converts an {@link ApiException} into the standard HTTP error envelope.
 */
public final class ErrorWriter {

    private ErrorWriter() {
    }

    public static String write(Response response, ApiException exception) {
        response.status(exception.status());
        response.type(CONTENT_TYPE_JSON);
        return body(response, exception);
    }

    public static String body(ApiException exception) {
        return JsonUtils.write(ErrorResponse.of(
                exception.code(),
                exception.entity(),
                exception.reason()
        ));
    }

    private static String body(Response response, ApiException exception) {
        String body = body(exception);
        response.body(body);
        return body;
    }
}
