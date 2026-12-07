package com.urlshortener.metrics;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HttpRoutesTest {

    @Test
    void keepsKnownExactRoutes() {
        assertThat(HttpRoutes.normalize("/health")).isEqualTo("/health");
        assertThat(HttpRoutes.normalize("/metrics")).isEqualTo("/metrics");
        assertThat(HttpRoutes.normalize("/v1/generate")).isEqualTo("/v1/generate");
    }

    @Test
    void normalizesCanonicalShortUrlRoutes() {
        assertThat(HttpRoutes.normalize("/v1/short-url/abc123")).isEqualTo("/v1/short-url/:id");
        assertThat(HttpRoutes.normalize("/v1/short-url/aB12Z9/")).isEqualTo("/v1/short-url/:id");
    }

    @Test
    void normalizesRootShortUrlRoutes() {
        assertThat(HttpRoutes.normalize("/abc123")).isEqualTo("/:id");
        assertThat(HttpRoutes.normalize("/aB1Z/")).isEqualTo("/:id");
    }

    @Test
    void marksUnknownRoutesAndInvalidCodesAsUnmatched() {
        assertThat(HttpRoutes.normalize("/v1/does-not-exist")).isEqualTo("unmatched");
        assertThat(HttpRoutes.normalize("/")).isEqualTo("unmatched");
        assertThat(HttpRoutes.normalize("/abc")).isEqualTo("unmatched");
        assertThat(HttpRoutes.normalize("/abc-123")).isEqualTo("unmatched");
        assertThat(HttpRoutes.normalize("/v1/short-url/abc-123")).isEqualTo("unmatched");
        assertThat(HttpRoutes.normalize("v1/generate")).isEqualTo("unmatched");
        assertThat(HttpRoutes.normalize("")).isEqualTo("unmatched");
        assertThat(HttpRoutes.normalize(null)).isEqualTo("unmatched");
    }
}
