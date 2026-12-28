package com.urlshortener.transformers;

import com.urlshortener.exception.ApiException;
import com.urlshortener.exception.RepositoryException;
import com.urlshortener.instrumentation.InstrumentationService;
import com.urlshortener.model.Result;
import com.urlshortener.utils.JsonUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import spark.Request;
import spark.Response;
import spark.Route;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class HttpResponseTransformerTest {

    private static final String ENDPOINT = "overview";

    private InstrumentationService instrumentation;
    private HttpResponseTransformer transformer;
    private Request request;
    private Response response;

    @BeforeEach
    void setUp() {
        instrumentation = mock(InstrumentationService.class);
        transformer = new HttpResponseTransformer(instrumentation);
        request = mock(Request.class);
        response = mock(Response.class);
    }

    @Test
    void writesSuccessDataAsJsonAndRecordsOk() throws Exception {
        Map<String, Object> body = Map.of("success", true);

        Object result = route(req -> Result.success(body)).handle(request, response);

        assertThat(result).isEqualTo(JsonUtils.write(body));
        verify(response).type("application/json");
        verify(instrumentation).analyticsApiCompleted(eq(ENDPOINT), eq("ok"), any(Duration.class));
    }

    @Test
    void throwsClientErrorResultAndRecordsClientError() {
        ApiException error = new ApiException(400, "900400", "dim", "Dimension is invalid");
        Route route = route(req -> Result.error(error));

        assertThatThrownBy(() -> route.handle(request, response)).isSameAs(error);
        verify(instrumentation).analyticsApiCompleted(eq(ENDPOINT), eq("client_error"), any(Duration.class));
    }

    @Test
    void recordsServerErrorForFiveHundredApiException() {
        ApiException error = new ApiException(500, "900500", "analytics", "Unavailable");
        Route route = route(req -> Result.error(error));

        assertThatThrownBy(() -> route.handle(request, response)).isSameAs(error);
        verify(instrumentation).analyticsApiCompleted(eq(ENDPOINT), eq("server_error"), any(Duration.class));
    }

    @Test
    void recordsServerErrorAndRethrowsUnexpectedFailure() {
        RepositoryException failure = new RepositoryException("boom", null);
        Route route = route(req -> {
            throw failure;
        });

        assertThatThrownBy(() -> route.handle(request, response)).isSameAs(failure);
        verify(instrumentation).analyticsApiCompleted(eq(ENDPOINT), eq("server_error"), any(Duration.class));
    }

    private Route route(HttpResponseTransformer.Handler<Object> handler) {
        return transformer.transform(ENDPOINT, handler);
    }
}
