package com.urlshortener.interceptors;

import com.urlshortener.instrumentation.InstrumentationService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import spark.Request;
import spark.Response;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class HttpMetricsFilterTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final HttpMetricsFilter filter = new HttpMetricsFilter(new InstrumentationService(registry));

    @Test
    void recordsOneRequestAndLatencySamplePerCompletedRequest() {
        StubRequest request = new StubRequest();
        StubResponse response = new StubResponse();

        filter.before(request, response);
        filter.after(request, response);

        assertThat(registry.get(InstrumentationService.HTTP_REQUESTS).counter().count()).isEqualTo(1.0);
        assertThat(registry.get(InstrumentationService.HTTP_REQUEST_DURATION).timer().count()).isEqualTo(1);
    }

    @Test
    void toleratesRequestsWithoutAStartTimestamp() {
        assertThatCode(() -> filter.after(new StubRequest(), new StubResponse()))
                .doesNotThrowAnyException();

        assertThat(registry.get(InstrumentationService.HTTP_REQUEST_DURATION).timer().count()).isEqualTo(1);
    }

    private static final class StubRequest extends Request {

        private final Map<String, Object> attributes = new HashMap<>();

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
            return "/v1/short-url/abc";
        }
    }

    private static final class StubResponse extends Response {

        @Override
        public int status() {
            return 302;
        }
    }
}
