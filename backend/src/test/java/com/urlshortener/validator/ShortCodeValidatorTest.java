package com.urlshortener.validator;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ShortCodeValidatorTest {

    @Test
    void acceptsBase62CodesOfSupportedLengths() {
        assertThat(ShortCodeValidator.isValid("aB12Z9")).isTrue();
        assertThat(ShortCodeValidator.isValid("abc")).isFalse();
        assertThat(ShortCodeValidator.isValid("abcdefg")).isFalse();
    }

    @Test
    void rejectsPathTraversalAndSpecialCharacters() {
        assertThat(ShortCodeValidator.isValid("../etc")).isFalse();
        assertThat(ShortCodeValidator.isValid("abc-12")).isFalse();
        assertThat(ShortCodeValidator.isValid("abc 12")).isFalse();
        assertThat(ShortCodeValidator.isValid(null)).isFalse();
    }
}
