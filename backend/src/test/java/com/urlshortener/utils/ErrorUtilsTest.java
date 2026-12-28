package com.urlshortener.utils;

import com.urlshortener.exception.ApiException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ErrorUtilsTest {

    @Test
    void exposesTheStableErrorContract() {
        assertError(ErrorUtils.missingMandatoryField(), 400, "901400", "url");
        assertError(ErrorUtils.invalidUrlFormat(), 400, "900400", "url");
        assertError(ErrorUtils.unauthorized(), 401, "900401", "auth");
        assertError(ErrorUtils.shortUrlNotFound(), 404, "900404", "url");
        assertError(ErrorUtils.routeNotFound(), 404, "900404", "route");
        assertError(ErrorUtils.internalServerError(), 500, "900500", "internal");
    }

    @Test
    void exposesCustomExpiryAndCodeErrorContract() {
        assertError(ErrorUtils.invalidExpiryTime(), 400, "900400", "expires_at");
        assertThat(ErrorUtils.invalidExpiryTime().reason()).isEqualTo("Invalid expiry time");
        assertError(ErrorUtils.expiryMustBeInFuture(), 400, "900400", "expires_at");
        assertThat(ErrorUtils.expiryMustBeInFuture().reason()).isEqualTo("Expiry time must be in the future");
        assertError(ErrorUtils.expiryTooFar(), 400, "900400", "expires_at");
        assertThat(ErrorUtils.expiryTooFar().reason()).isEqualTo("Expiry time cannot exceed 30 days");

        assertError(ErrorUtils.invalidCustomShortCode(), 400, "900400", "short_code");
        assertThat(ErrorUtils.invalidCustomShortCode().reason()).isEqualTo("Invalid custom short code");
        assertError(ErrorUtils.customShortCodeTaken(), 409, "900409", "short_code");
        assertThat(ErrorUtils.customShortCodeTaken().reason()).isEqualTo("Custom short code already in use");
        assertError(ErrorUtils.customShortCodeTaken(new RuntimeException("boom")), 409, "900409", "short_code");
    }

    @Test
    void exposesAnalyticsErrorContract() {
        assertError(ErrorUtils.analyticsDateFormat(), 400, "900400", "date_range");
        assertThat(ErrorUtils.analyticsDateFormat().reason()).isEqualTo("Date must be YYYY-MM-DD");
        assertError(ErrorUtils.analyticsDateOrder(), 400, "900400", "date_range");
        assertThat(ErrorUtils.analyticsDateOrder().reason()).isEqualTo("from must not be after to");
        assertError(ErrorUtils.analyticsDateRangeTooLarge(90), 400, "900400", "date_range");
        assertThat(ErrorUtils.analyticsDateRangeTooLarge(90).reason()).isEqualTo("Date range exceeds 90 days");
        assertError(ErrorUtils.analyticsDimension(), 400, "900400", "dim");
        assertError(ErrorUtils.analyticsPage(), 400, "900400", "page");
        assertError(ErrorUtils.analyticsSize(), 400, "900400", "size");
        assertError(ErrorUtils.analyticsShortCodeNotFound(), 404, "900404", "short_code");
        assertThat(ErrorUtils.analyticsShortCodeNotFound().reason()).isEqualTo("Short code not found");
    }

    private static void assertError(ApiException exception, int status, String code, String entity) {
        assertThat(exception.status()).isEqualTo(status);
        assertThat(exception.code()).isEqualTo(code);
        assertThat(exception.entity()).isEqualTo(entity);
        assertThat(exception.reason()).isNotBlank();
    }
}
