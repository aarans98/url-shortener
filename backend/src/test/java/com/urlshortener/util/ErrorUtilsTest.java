package com.urlshortener.util;

import com.urlshortener.model.ApiException;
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

    private static void assertError(ApiException exception, int status, String code, String entity) {
        assertThat(exception.status()).isEqualTo(status);
        assertThat(exception.code()).isEqualTo(code);
        assertThat(exception.entity()).isEqualTo(entity);
        assertThat(exception.reason()).isNotBlank();
    }
}
