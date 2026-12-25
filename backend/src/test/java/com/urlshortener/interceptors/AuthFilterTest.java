package com.urlshortener.interceptors;

import com.urlshortener.AppConfig;
import com.urlshortener.instrumentation.InstrumentationService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import spark.HaltException;
import spark.Request;
import spark.Response;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class AuthFilterTest {

    private final AppConfig config = AppConfig.fromMap(Map.of(
            "DB_PASSWORD", "test-db-password",
            "BASIC_AUTH_USERNAME", "admin",
            "BASIC_AUTH_PASSWORD", "admin"));
    private final AuthFilter filter = new AuthFilter(config);

    @Test
    void acceptsValidCredentialsAndPreflightRequests() {
        assertThatCode(() -> filter.handle(
                request("POST", basic("admin", "admin")), new StubResponse()))
                .doesNotThrowAnyException();
        assertThatCode(() -> filter.handle(
                request("OPTIONS", null), new StubResponse()))
                .doesNotThrowAnyException();
    }

    @Test
    void haltsWithUnauthorizedWhenTheHeaderIsMissingOrNotBasic() {
        assertUnauthorized(filter, request("POST", null));
        assertUnauthorized(filter, request("POST", "Bearer token"));
        assertUnauthorized(filter, request("POST", "BasicNoSpace"));
    }

    @Test
    void haltsWithUnauthorizedWhenTheCredentialsDoNotMatch() {
        assertUnauthorized(new AuthFilter(config, new InstrumentationService(new SimpleMeterRegistry())),
                request("POST", basic("admin", "wrong")));
        assertUnauthorized(filter, request("POST", basic("wrong", "admin")));
    }

    private static void assertUnauthorized(AuthFilter filter, StubRequest request) {
        StubResponse response = new StubResponse();

        assertThatExceptionOfType(HaltException.class)
                .isThrownBy(() -> filter.handle(request, response))
                .satisfies(halt -> {
                    assertThat(halt.statusCode()).isEqualTo(401);
                    assertThat(halt.body()).contains("900401").contains("auth");
                });

        assertThat(response.type).isEqualTo("application/json");
        assertThat(response.headers).containsEntry("WWW-Authenticate", "Basic realm=\"url-shortener\"");
    }

    private static StubRequest request(String method, String authorization) {
        Map<String, String> headers = new HashMap<>();
        if (authorization != null) {
            headers.put("Authorization", authorization);
        }
        return new StubRequest(method, headers);
    }

    private static String basic(String username, String password) {
        return "Basic " + Base64.getEncoder().encodeToString(
                (username + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    private static final class StubRequest extends Request {

        private final String method;
        private final Map<String, String> headers;

        private StubRequest(String method, Map<String, String> headers) {
            this.method = method;
            this.headers = headers;
        }

        @Override
        public String requestMethod() {
            return method;
        }

        @Override
        public String headers(String header) {
            return headers.get(header);
        }

        @Override
        public String pathInfo() {
            return "/v1/generate";
        }
    }

    private static final class StubResponse extends Response {

        private final Map<String, String> headers = new HashMap<>();
        private String type;

        @Override
        public void header(String header, String value) {
            headers.put(header, value);
        }

        @Override
        public void type(String contentType) {
            type = contentType;
        }
    }
}
