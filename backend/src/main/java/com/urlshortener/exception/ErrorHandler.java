package com.urlshortener.exception;

import com.urlshortener.instrumentation.HttpRoutes;
import com.urlshortener.instrumentation.InstrumentationService;
import com.urlshortener.exception.ApiException;
import com.urlshortener.utils.ErrorUtils;
import com.urlshortener.utils.ErrorWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import spark.Request;
import spark.Response;

import static spark.Spark.exception;

public final class ErrorHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(ErrorHandler.class);

    private final InstrumentationService instrumentation;

    public ErrorHandler(InstrumentationService instrumentation) {
        this.instrumentation = instrumentation;
    }

    public void register() {
        exception(ApiException.class, (exception, request, response) ->
                write(request, response, exception));

        exception(Exception.class, (exception, request, response) -> {
            LOGGER.error("Unhandled error for {} {}", request.requestMethod(), request.pathInfo(), exception);
            write(request, response, ErrorUtils.internalServerError());
        });
    }

    public Object notFound(Request request, Response response) {
        return write(request, response, ErrorUtils.routeNotFound());
    }

    private Object write(Request request, Response response, ApiException error) {
        instrumentation.httpRequestFailed(
                request.requestMethod(),
                HttpRoutes.normalize(request.pathInfo()),
                error.status(),
                error.code(),
                error.entity(),
                error.reason()
        );
        return ErrorWriter.write(response, error);
    }
}
