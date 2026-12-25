package com.urlshortener.validators;

import com.urlshortener.contracts.GenerateUrlRequest;
import com.urlshortener.exception.ApiException;
import org.junit.jupiter.api.Test;
import spark.Request;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GenerateUrlRequestValidatorTest {

    private static final Instant NOW = Instant.parse("2026-06-01T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final GenerateUrlRequestValidator validator = new GenerateUrlRequestValidator(8_192, CLOCK);

    @Test
    void acceptsValidRequestWithNoOptionalFields() {
        GenerateUrlRequest payload = validator.validate(new StubRequest("{\"url\":\"https://example.com\"}"));
        assertThat(payload.url()).isEqualTo("https://example.com");
        assertThat(payload.customCode()).isNull();
        assertThat(payload.expiresAt()).isNull();
    }

    @Test
    void acceptsCustomCodeAndExpiryWithin30Days() {
        long expiresAt = NOW.plusSeconds(30L * 24 * 60 * 60).getEpochSecond(); // exactly 30 days
        String body = "{\"url\":\"https://example.com\",\"custom_code\":\"launch-2027\",\"expires_at\":" + expiresAt + "}";
        GenerateUrlRequest payload = validator.validate(new StubRequest(body));

        assertThat(payload.customCode()).isEqualTo("launch-2027");
        assertThat(payload.expiresAt()).isEqualTo(expiresAt);
    }

    @Test
    void trimsCustomCodeAndAcceptsMinMaxLengths() {
        GenerateUrlRequest min = validator.validate(new StubRequest("{\"url\":\"https://e.com\",\"custom_code\":\" abcd \"}"));
        assertThat(min.customCode()).isEqualTo("abcd");

        String maxCode = "a" + "b".repeat(63);
        GenerateUrlRequest max = validator.validate(new StubRequest("{\"url\":\"https://e.com\",\"custom_code\":\"" + maxCode + "\"}"));
        assertThat(max.customCode()).isEqualTo(maxCode);
    }

    @Test
    void rejectsMissingOrBlankUrl() {
        assertMissing("{\"url\":\"\"}");
        assertMissing("{\"url\":\"   \"}");
        assertMissing("{\"custom_code\":\"abcd\"}");
        assertMissing("   ");
    }

    private void assertMissing(String body) {
        assertThatThrownBy(() -> validator.validate(new StubRequest(body)))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.status()).isEqualTo(400);
                    assertThat(e.code()).isEqualTo("901400");
                });
    }

    @Test
    void rejectsInvalidJsonAndBodyTooLarge() {
        assertThatThrownBy(() -> validator.validate(new StubRequest("{")))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.status()).isEqualTo(400);
                    assertThat(e.code()).isEqualTo("900400");
                    assertThat(e.entity()).isEqualTo("url");
                });

        assertThatThrownBy(() -> validator.validate(new StubRequest("{\"url\":\"" + "x".repeat(9000) + "\"}")))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.status()).isEqualTo(413));
    }

    @Test
    void rejectsInvalidExpiryCases() {
        long past = NOW.minusSeconds(1).getEpochSecond();
        long now = NOW.getEpochSecond();
        long over30 = NOW.plusSeconds(30L * 24 * 60 * 60 + 1).getEpochSecond();

        assertExpiryError("{\"url\":\"https://e.com\",\"expires_at\":" + past + "}", "Expiry time must be in the future");
        assertExpiryError("{\"url\":\"https://e.com\",\"expires_at\":" + now + "}", "Expiry time must be in the future");
        assertExpiryError("{\"url\":\"https://e.com\",\"expires_at\":" + over30 + "}", "Expiry time cannot exceed 30 days");
        assertExpiryError("{\"url\":\"https://e.com\",\"expires_at\":\" tomorrow \"}", "Invalid expiry time");
        assertExpiryError("{\"url\":\"https://e.com\",\"expires_at\":1.5}", "Invalid expiry time");
    }

    private void assertExpiryError(String body, String reason) {
        assertThatThrownBy(() -> validator.validate(new StubRequest(body)))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.status()).isEqualTo(400);
                    assertThat(e.code()).isEqualTo("900400");
                    assertThat(e.entity()).isEqualTo("expires_at");
                    assertThat(e.reason()).isEqualTo(reason);
                });
    }

    @Test
    void rejectsInvalidCustomCodes() {
        assertCodeError("{\"url\":\"https://e.com\",\"custom_code\":\"abc\"}"); // too short
        assertCodeError("{\"url\":\"https://e.com\",\"custom_code\":\"" + "a".repeat(65) + "\"}");
        assertCodeError("{\"url\":\"https://e.com\",\"custom_code\":\"-bad\"}");
        assertCodeError("{\"url\":\"https://e.com\",\"custom_code\":\"_bad\"}");
        assertCodeError("{\"url\":\"https://e.com\",\"custom_code\":\"bad space\"}");
        assertCodeError("{\"url\":\"https://e.com\",\"custom_code\":\"health\"}");
        assertCodeError("{\"url\":\"https://e.com\",\"custom_code\":\"METRICS\"}");
        assertCodeError("{\"url\":\"https://e.com\",\"custom_code\":\"v1\"}");
        assertCodeError("{\"url\":\"https://e.com\",\"custom_code\":123}");
    }

    private void assertCodeError(String body) {
        assertThatThrownBy(() -> validator.validate(new StubRequest(body)))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.status()).isEqualTo(400);
                    assertThat(e.code()).isEqualTo("900400");
                    assertThat(e.entity()).isEqualTo("short_code");
                    assertThat(e.reason()).isEqualTo("Invalid custom short code");
                });
    }

    private static final class StubRequest extends Request {
        private final String body;
        private final Map<String, String> headers = new HashMap<>();

        private StubRequest(String body) {
            this.body = body;
        }

        @Override
        public String body() {
            return body;
        }

        @Override
        public byte[] bodyAsBytes() {
            return body == null ? null : body.getBytes(StandardCharsets.UTF_8);
        }

        @Override
        public String headers(String header) {
            return headers.get(header);
        }
    }
}
