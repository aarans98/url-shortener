package com.urlshortener.validators;

import com.urlshortener.exception.ApiException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UrlValidatorTest {

    private final UrlValidator validator = new UrlValidator();

    @Test
    void acceptsHttpAndHttpsUrls() {
        assertThat(validator.validateAndNormalize("https://example.com/path?q=1#fragment"))
                .isEqualTo("https://example.com/path?q=1#fragment");
        assertThat(validator.validateAndNormalize("  http://localhost:8080/health  "))
                .isEqualTo("http://localhost:8080/health");
        assertThat(validator.validateAndNormalize("HTTPS://EXAMPLE.COM/Path"))
                .isEqualTo("https://EXAMPLE.COM/Path");
    }

    @Test
    void rejectsMissingUrlWithTheMissingFieldCode() {
        assertThatThrownBy(() -> validator.validateAndNormalize("  "))
                .isInstanceOfSatisfying(ApiException.class, exception -> {
                    assertThat(exception.status()).isEqualTo(400);
                    assertThat(exception.code()).isEqualTo("901400");
                });
        assertThatThrownBy(() -> validator.validateAndNormalize(null))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.code()).isEqualTo("901400"));
    }

    @Test
    void rejectsRelativeUrlsWithoutAScheme() {
        assertThatThrownBy(() -> validator.validateAndNormalize("/relative/path"))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.code()).isEqualTo("900400"));
        assertThatThrownBy(() -> validator.validateAndNormalize("example.com/path"))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.code()).isEqualTo("900400"));
    }

    @Test
    void rejectsNonHttpSchemes() {
        assertThatThrownBy(() -> validator.validateAndNormalize("javascript:alert(1)"))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.code()).isEqualTo("900400"));
        assertThatThrownBy(() -> validator.validateAndNormalize("ftp://example.com/file"))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.code()).isEqualTo("900400"));
    }

    @Test
    void rejectsUrlsWithoutAHost() {
        assertThatThrownBy(() -> validator.validateAndNormalize("https:///path"))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> validator.validateAndNormalize("not a url"))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void rejectsCredentialsEmbeddedInTheUrl() {
        assertThatThrownBy(() -> validator.validateAndNormalize("https://user:pass@example.com"))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.code()).isEqualTo("900400"));
    }

    @Test
    void rejectsUrlsLongerThanTheColumn() {
        String tooLong = "https://example.com/" + "a".repeat(UrlValidator.MAX_URL_LENGTH);
        assertThatThrownBy(() -> validator.validateAndNormalize(tooLong))
                .isInstanceOfSatisfying(ApiException.class, exception ->
                        assertThat(exception.code()).isEqualTo("900400"));
    }
}
