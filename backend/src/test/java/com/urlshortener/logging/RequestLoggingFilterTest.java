package com.urlshortener.logging;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import spark.Request;
import spark.Response;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class RequestLoggingFilterTest {

    private final RequestLoggingFilter filter = new RequestLoggingFilter();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void acceptsSafeRequestIds() {
        assertThat(RequestLoggingFilter.sanitizeRequestId("abc-123_DEF.456")).isEqualTo("abc-123_DEF.456");
    }

    @Test
    void rejectsMissingOrUnsafeRequestIds() {
        assertThat(RequestLoggingFilter.sanitizeRequestId(null)).isNull();
        assertThat(RequestLoggingFilter.sanitizeRequestId("")).isNull();
        assertThat(RequestLoggingFilter.sanitizeRequestId("   ")).isNull();
        assertThat(RequestLoggingFilter.sanitizeRequestId("bad value")).isNull();
        assertThat(RequestLoggingFilter.sanitizeRequestId("bad\nvalue")).isNull();
        assertThat(RequestLoggingFilter.sanitizeRequestId("x".repeat(129))).isNull();
    }

    @Test
    void trimsAcceptedRequestIds() {
        assertThat(RequestLoggingFilter.sanitizeRequestId("  req-1  ")).isEqualTo("req-1");
    }

    @Test
    void afterLogsGeneratedRequestIdWhenClientSendsNone() {
        StubRequest request = new StubRequest();
        StubResponse response = new StubResponse();

        filter.before(request, response);
        assertThatCode(() -> filter.after(request, response)).doesNotThrowAnyException();

        String responseRequestId = response.headers.get(RequestLoggingFilter.REQUEST_ID_HEADER);
        assertThat(responseRequestId).isNotBlank();
        assertThat(request.attributes).containsEntry(RequestLoggingFilter.REQUEST_ID_HEADER, responseRequestId);
        assertThat(MDC.get("requestId")).isEqualTo(responseRequestId);
        assertThat(MDC.get("route")).isEqualTo("/health");
    }

    @Test
    void afterLogsClientSuppliedRequestId() {
        StubRequest request = new StubRequest();
        request.headers.put(RequestLoggingFilter.REQUEST_ID_HEADER, "client-req-1");
        StubResponse response = new StubResponse();

        filter.before(request, response);
        filter.after(request, response);

        assertThat(MDC.get("requestId")).isEqualTo("client-req-1");
        assertThat(response.headers).containsEntry(RequestLoggingFilter.REQUEST_ID_HEADER, "client-req-1");
    }

    @Test
    void afterLogsServerErrorsAtErrorLevel() {
        StubRequest request = new StubRequest();
        StubResponse response = new StubResponse(500);

        filter.before(request, response);
        assertThatCode(() -> filter.after(request, response)).doesNotThrowAnyException();

        assertThat(MDC.get("status")).isEqualTo("500");
    }

    @Test
    void afterToleratesMissingStartTime() {
        StubRequest request = new StubRequest();
        StubResponse response = new StubResponse();

        assertThatCode(() -> filter.after(request, response)).doesNotThrowAnyException();

        assertThat(MDC.get("latency_ms")).isNotNull();
    }

    private static final class StubRequest extends Request {

        private final Map<String, Object> attributes = new HashMap<>();
        private final Map<String, String> headers = new HashMap<>();

        @Override
        public String headers(String header) {
            return headers.get(header);
        }

        @Override
        public void attribute(String attribute, Object value) {
            attributes.put(attribute, value);
        }

        @SuppressWarnings("unchecked")
        @Override
        public <T> T attribute(String attribute) {
            return (T) attributes.get(attribute);
        }

        @Override
        public String requestMethod() {
            return "GET";
        }

        @Override
        public String pathInfo() {
            return "/health";
        }
    }

    private static final class StubResponse extends Response {

        private final Map<String, String> headers = new HashMap<>();
        private final int status;

        private StubResponse() {
            this(200);
        }

        private StubResponse(int status) {
            this.status = status;
        }

        @Override
        public void header(String header, String value) {
            headers.put(header, value);
        }

        @Override
        public int status() {
            return status;
        }
    }
}
