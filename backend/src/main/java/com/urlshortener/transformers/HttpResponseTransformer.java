package com.urlshortener.transformers;

import com.urlshortener.exception.ApiException;
import com.urlshortener.instrumentation.InstrumentationService;
import com.urlshortener.model.Result;
import com.urlshortener.utils.JsonUtils;
import spark.Request;
import spark.Route;

import java.time.Duration;

import static com.urlshortener.constants.CommonConstant.CONTENT_TYPE_JSON;

public final class HttpResponseTransformer {

    private static final String OUTCOME_OK = "ok";
    private static final String OUTCOME_CLIENT_ERROR = "client_error";
    private static final String OUTCOME_SERVER_ERROR = "server_error";

    private final InstrumentationService instrumentation;

    public HttpResponseTransformer(InstrumentationService instrumentation) {
        this.instrumentation = instrumentation;
    }

    public <T> Route transform(String endpoint, Handler<T> handler) {
        return (request, response) -> {
            response.type(CONTENT_TYPE_JSON);
            long started = System.nanoTime();
            String outcome = OUTCOME_OK;
            try {
                Result<T> result = handler.handle(request);
                if (result.hasErrors()) {
                    throw result.error();
                }
                return JsonUtils.write(result.data());
            } catch (ApiException exception) {
                outcome = exception.status() < 500 ? OUTCOME_CLIENT_ERROR : OUTCOME_SERVER_ERROR;
                throw exception;
            } catch (RuntimeException exception) {
                outcome = OUTCOME_SERVER_ERROR;
                throw exception;
            } finally {
                instrumentation.analyticsApiCompleted(endpoint, outcome, Duration.ofNanos(System.nanoTime() - started));
            }
        };
    }

    @FunctionalInterface
    public interface Handler<T> {
        Result<T> handle(Request request);
    }
}
