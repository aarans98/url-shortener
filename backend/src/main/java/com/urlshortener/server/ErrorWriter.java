package com.urlshortener.server;

import com.urlshortener.api.dto.ErrorResponse;
import com.urlshortener.util.Json;
import spark.Response;

public final class ErrorWriter {

    private ErrorWriter() {
    }

    public static void write(
            Response response,
            int status,
            String code,
            String entity,
            String cause
    ) {
        response.status(status);
        response.type("application/json");
        response.body(Json.write(ErrorResponse.of(code, entity, cause)));
    }

    public static String body(String code, String entity, String cause) {
        return Json.write(ErrorResponse.of(code, entity, cause));
    }
}
