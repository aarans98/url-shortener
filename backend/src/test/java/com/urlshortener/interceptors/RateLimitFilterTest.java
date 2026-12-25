package com.urlshortener.interceptors;

import com.urlshortener.instrumentation.InstrumentationService;
import org.junit.jupiter.api.Test;
import spark.HaltException;
import spark.Request;
import spark.Response;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class RateLimitFilterTest {

    private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");

    private final MutableClock clock = new MutableClock(START);
    private final StubResponse response = new StubResponse();

    @Test
    void allowsRequestsUpToTheLimitAndPublishesTheBudgetHeaders() {
        RateLimitFilter filter = filter(true, 2, 60);

        filter.handle(request("POST", null, "10.0.0.1"), response);
        assertThat(response.headers)
                .containsEntry("X-RateLimit-Limit", "2")
                .containsEntry("X-RateLimit-Remaining", "1")
                .containsEntry("X-RateLimit-Reset", "60");

        filter.handle(request("POST", null, "10.0.0.1"), response);
        assertThat(response.headers)
                .containsEntry("X-RateLimit-Remaining", "0");
    }

    @Test
    void haltsWithTooManyRequestsWhenTheWindowIsExhausted() {
        RateLimitFilter filter = filter(true, 1, 60);
        filter.handle(request("POST", basic("admin", "secret"), "10.0.0.1"), response);

        assertThatExceptionOfType(HaltException.class)
                .isThrownBy(() -> filter.handle(
                        request("POST", basic("admin", "secret"), "10.0.0.1"), response))
                .satisfies(halt -> {
                    assertThat(halt.statusCode()).isEqualTo(429);
                    assertThat(halt.body()).contains("900429").contains("rate_limit");
                });

        assertThat(response.type).isEqualTo("application/json");
        assertThat(response.headers).containsEntry("Retry-After", "60");
    }

    @Test
    void reportsAnonymousUsersCoarselyWhenTheLimitIsExceeded() {
        RateLimitFilter filter = filter(true, 1, 60);
        filter.handle(request("POST", basic(":", "ignored"), "10.0.0.1"), response);
        assertThatExceptionOfType(HaltException.class)
                .isThrownBy(() -> filter.handle(
                        request("POST", basic(":", "ignored"), "10.0.0.1"), response));

        RateLimitFilter named = filter(true, 1, 60);
        named.handle(request("POST", basic("admin", "secret"), "10.0.0.2"), response);
        assertThatExceptionOfType(HaltException.class)
                .isThrownBy(() -> named.handle(
                        request("POST", basic("admin", "secret"), "10.0.0.2"), response));
    }

    @Test
    void startsANewWindowOnceThePreviousOneHasElapsed() {
        RateLimitFilter filter = filter(true, 1, 60);
        filter.handle(request("POST", null, "10.0.0.1"), response);

        clock.advance(Duration.ofSeconds(61));

        assertThatCode(() -> filter.handle(request("POST", null, "10.0.0.1"), response))
                .doesNotThrowAnyException();
        assertThat(response.headers).containsEntry("X-RateLimit-Remaining", "0");
    }

    @Test
    void usesConfiguredAppConfigValues() {
        RateLimitFilter filter = new RateLimitFilter(
                com.urlshortener.AppConfig.fromMap(java.util.Map.of(
                        "DB_PASSWORD", "test-db-password",
                        "BASIC_AUTH_USERNAME", "admin",
                        "BASIC_AUTH_PASSWORD", "secret",
                        "RATE_LIMIT_ENABLED", "true",
                        "RATE_LIMIT_GENERATE_REQUESTS", "1",
                        "RATE_LIMIT_WINDOW_SECONDS", "60"
                )),
                InstrumentationService.noop()
        );

        filter.handle(request("POST", null, "10.0.0.9"), response);
        assertThatExceptionOfType(HaltException.class)
                .isThrownBy(() -> filter.handle(request("POST", null, "10.0.0.9"), response))
                .satisfies(halt -> assertThat(halt.statusCode()).isEqualTo(429));
    }

    @Test
    void skipsLimitingWhenDisabledOrForPreflightRequests() {
        RateLimitFilter disabled = filter(false, 1, 60);
        disabled.handle(request("POST", null, "10.0.0.1"), response);
        assertThatCode(() -> disabled.handle(request("POST", null, "10.0.0.1"), response))
                .doesNotThrowAnyException();

        RateLimitFilter enabled = filter(true, 1, 60);
        enabled.handle(request("OPTIONS", null, "10.0.0.1"), response);
        assertThatCode(() -> enabled.handle(request("OPTIONS", null, "10.0.0.1"), response))
                .doesNotThrowAnyException();
    }

    @Test
    void treatsMissingMalformedAndColonlessAuthorizationAsTheSameAnonymousUser() {
        RateLimitFilter anonymous = filter(true, 1, 60);
        anonymous.handle(request("POST", null, "10.0.0.1"), response);
        assertThatExceptionOfType(HaltException.class)
                .isThrownBy(() -> anonymous.handle(
                        request("POST", "Bearer token", "10.0.0.1"), response));

        RateLimitFilter malformed = filter(true, 1, 60);
        malformed.handle(request("POST", "Basic !!!not-base64!!!", "10.0.0.1"), response);
        assertThatExceptionOfType(HaltException.class)
                .isThrownBy(() -> malformed.handle(
                        request("POST", null, "10.0.0.1"), response));

        RateLimitFilter colonless = filter(true, 1, 60);
        colonless.handle(request("POST", encoded("admin"), "10.0.0.1"), response);
        assertThatExceptionOfType(HaltException.class)
                .isThrownBy(() -> colonless.handle(
                        request("POST", null, "10.0.0.1"), response));

        RateLimitFilter unknownIp = filter(true, 1, 60);
        unknownIp.handle(request("POST", null, null), response);
        assertThatExceptionOfType(HaltException.class)
                .isThrownBy(() -> unknownIp.handle(request("POST", null, null), response));
    }

    @Test
    void dropsWindowsThatHaveBeenIdleForTwoWindows() throws Exception {
        RateLimitFilter filter = filter(true, 10, 60);
        filter.handle(request("POST", null, "10.0.0.1"), response);

        clock.advance(Duration.ofSeconds(61));
        filter.handle(request("POST", null, "10.0.0.2"), response);

        clock.advance(Duration.ofSeconds(61));
        filter.cleanupExpired();

        assertThat(windowsOf(filter)).hasSize(1);
    }

    private RateLimitFilter filter(boolean enabled, int maxRequests, int windowSeconds) {
        return new RateLimitFilter(
                enabled,
                maxRequests,
                windowSeconds,
                InstrumentationService.noop(),
                clock
        );
    }

    @SuppressWarnings("unchecked")
    private static Map<String, ?> windowsOf(RateLimitFilter filter) throws ReflectiveOperationException {
        Field windows = RateLimitFilter.class.getDeclaredField("windows");
        windows.setAccessible(true);
        return (Map<String, ?>) windows.get(filter);
    }

    private static StubRequest request(String method, String authorization, String ip) {
        Map<String, String> headers = new HashMap<>();
        if (authorization != null) {
            headers.put("Authorization", authorization);
        }
        return new StubRequest(method, headers, ip);
    }

    private static String basic(String username, String password) {
        return encoded(username + ":" + password);
    }

    private static String encoded(String credentials) {
        return "Basic " + Base64.getEncoder()
                .encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
    }

    private static final class MutableClock extends Clock {

        private Instant instant;

        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        private void advance(Duration duration) {
            instant = instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    private static final class StubRequest extends Request {

        private final String method;
        private final Map<String, String> headers;
        private final String ip;

        private StubRequest(String method, Map<String, String> headers, String ip) {
            this.method = method;
            this.headers = headers;
            this.ip = ip;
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
        public String ip() {
            return ip;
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
