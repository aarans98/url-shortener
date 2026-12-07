package com.urlshortener.logging;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RequestLoggingFilterTest {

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
}
