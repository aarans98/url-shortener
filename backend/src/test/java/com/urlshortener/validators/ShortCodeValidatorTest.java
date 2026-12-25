package com.urlshortener.validators;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ShortCodeValidatorTest {

    @Test
    void acceptsGeneratedAndCustomCodeLengths() {
        assertThat(ShortCodeValidator.isValid("aB12Z9")).isTrue();
        assertThat(ShortCodeValidator.isValid("abcd")).isTrue(); // min 4
        assertThat(ShortCodeValidator.isValid("a".repeat(64))).isTrue(); // max 64
        assertThat(ShortCodeValidator.isValid("abc")).isFalse();
        assertThat(ShortCodeValidator.isValid("a".repeat(65))).isFalse();
    }

    @Test
    void acceptsHyphenUnderscoreCustomCodes() {
        assertThat(ShortCodeValidator.isValid("launch-2027")).isTrue();
        assertThat(ShortCodeValidator.isValid("my_link_1")).isTrue();
        assertThat(ShortCodeValidator.isValid("A-B_C-d")).isTrue();
    }

    @Test
    void rejectsInvalidCharsReservedNamesAndBadStart() {
        assertThat(ShortCodeValidator.isValid("../etc")).isFalse();
        assertThat(ShortCodeValidator.isValid("abc 12")).isFalse();
        assertThat(ShortCodeValidator.isValid("-abcd")).isFalse();
        assertThat(ShortCodeValidator.isValid("_abcd")).isFalse();
        assertThat(ShortCodeValidator.isValid("health")).isFalse();
        assertThat(ShortCodeValidator.isValid("METRICS")).isFalse();
        assertThat(ShortCodeValidator.isValid("v1")).isFalse();
        assertThat(ShortCodeValidator.isValid(null)).isFalse();
    }
}
