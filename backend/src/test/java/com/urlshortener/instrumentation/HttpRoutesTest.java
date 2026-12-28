package com.urlshortener.instrumentation;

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
    void keepsAnalyticsRoutes() {
        assertThat(HttpRoutes.normalize("/v1/analytics/overview")).isEqualTo("/v1/analytics/overview");
        assertThat(HttpRoutes.normalize("/v1/analytics/links/")).isEqualTo("/v1/analytics/links");
        assertThat(HttpRoutes.normalize("/v1/analytics/breakdown")).isEqualTo("/v1/analytics/breakdown");
        assertThat(HttpRoutes.normalize("/v1/analytics/heatmap")).isEqualTo("/v1/analytics/heatmap");
    }

    @Test
    void normalizesCanonicalShortUrlRoutes() {
        assertThat(HttpRoutes.normalize("/v1/short-url/abc123")).isEqualTo("/v1/short-url/:id");
        assertThat(HttpRoutes.normalize("/v1/short-url/aB12Z9/")).isEqualTo("/v1/short-url/:id");
        assertThat(HttpRoutes.normalize("/v1/short-url/launch-2027")).isEqualTo("/v1/short-url/:id");
    }

    @Test
    void normalizesRootShortUrlRoutes() {
        assertThat(HttpRoutes.normalize("/abc123")).isEqualTo("/:id");
        assertThat(HttpRoutes.normalize("/aB1Z/")).isEqualTo("/:id");
        assertThat(HttpRoutes.normalize("/launch-2027")).isEqualTo("/:id");
        assertThat(HttpRoutes.normalize("/my_link_1")).isEqualTo("/:id");
    }

    @Test
    void marksUnknownRoutesAndInvalidCodesAsUnmatched() {
        assertThat(HttpRoutes.normalize("/v1/does-not-exist")).isEqualTo("unmatched");
        assertThat(HttpRoutes.normalize("/")).isEqualTo("unmatched");
        assertThat(HttpRoutes.normalize("/abc")).isEqualTo("unmatched");
        assertThat(HttpRoutes.normalize("/-bad")).isEqualTo("unmatched");
        assertThat(HttpRoutes.normalize("/v1/short-url/-bad")).isEqualTo("unmatched");
        assertThat(HttpRoutes.normalize("v1/generate")).isEqualTo("unmatched");
        assertThat(HttpRoutes.normalize("")).isEqualTo("unmatched");
        assertThat(HttpRoutes.normalize(null)).isEqualTo("unmatched");
    }
}
