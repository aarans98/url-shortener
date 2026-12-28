package com.urlshortener.utils;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

class BasicAuthPrincipalTest {

    @Test
    void returnsUsernameFromBasicHeader() {
        assertThat(BasicAuthPrincipal.resolve(basic("alice:secret"))).isEqualTo("alice");
    }

    @Test
    void usesWholeDecodedValueWhenNoColonPresent() {
        assertThat(BasicAuthPrincipal.resolve(basic("alice"))).isEqualTo("alice");
    }

    @Test
    void acceptsLowercaseSchemeAndSurroundingWhitespace() {
        assertThat(BasicAuthPrincipal.resolve("basic " + encode("alice:secret") + " ")).isEqualTo("alice");
    }

    @Test
    void fallsBackToAnonymousForMissingOrNonBasicHeader() {
        assertThat(BasicAuthPrincipal.resolve(null)).isEqualTo("anonymous");
        assertThat(BasicAuthPrincipal.resolve("Bearer token")).isEqualTo("anonymous");
    }

    @Test
    void fallsBackToAnonymousForBlankUsernameOrInvalidBase64() {
        assertThat(BasicAuthPrincipal.resolve(basic(":secret"))).isEqualTo("anonymous");
        assertThat(BasicAuthPrincipal.resolve("Basic !!!not-base64!!!")).isEqualTo("anonymous");
    }

    private static String basic(String credentials) {
        return "Basic " + encode(credentials);
    }

    private static String encode(String credentials) {
        return Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
    }
}
