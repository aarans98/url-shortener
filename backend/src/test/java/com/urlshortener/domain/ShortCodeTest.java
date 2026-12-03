package com.urlshortener.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ShortCodeTest {

    @Test
    void acceptsBase62CodesOfSupportedLengths() {
        assertThat(ShortCode.isValid("aB12Z9")).isTrue();
        assertThat(ShortCode.isValid("abc")).isFalse();
        assertThat(ShortCode.isValid("abcdefg")).isFalse();
    }

    @Test
    void rejectsPathTraversalAndSpecialCharacters() {
        assertThat(ShortCode.isValid("../etc")).isFalse();
        assertThat(ShortCode.isValid("abc-12")).isFalse();
        assertThat(ShortCode.isValid("abc 12")).isFalse();
        assertThat(ShortCode.isValid(null)).isFalse();
    }
}
