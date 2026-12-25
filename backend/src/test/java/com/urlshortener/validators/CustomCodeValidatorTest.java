package com.urlshortener.validators;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CustomCodeValidatorTest {

    @Test
    void acceptsValidCustomCodes() {
        assertThat(CustomCodeValidator.isValid("abcd")).isTrue();
        assertThat(CustomCodeValidator.isValid("launch-2027")).isTrue();
        assertThat(CustomCodeValidator.isValid("my_link_1")).isTrue();
        assertThat(CustomCodeValidator.isValid("A-B_C-d")).isTrue();
        assertThat(CustomCodeValidator.isValid("a" + "b".repeat(63))).isTrue(); // max 64
    }

    @Test
    void rejectsInvalidLengthsAndCharacters() {
        assertThat(CustomCodeValidator.isValid("abc")).isFalse(); // min 4
        assertThat(CustomCodeValidator.isValid("a".repeat(65))).isFalse();
        assertThat(CustomCodeValidator.isValid("")).isFalse();
        assertThat(CustomCodeValidator.isValid("-abcd")).isFalse();
        assertThat(CustomCodeValidator.isValid("_abcd")).isFalse();
        assertThat(CustomCodeValidator.isValid("abc 12")).isFalse();
        assertThat(CustomCodeValidator.isValid("../etc")).isFalse();
        assertThat(CustomCodeValidator.isValid("abc/def")).isFalse();
        assertThat(CustomCodeValidator.isValid("héllo")).isFalse();
    }

    @Test
    void rejectsReservedNamesCaseInsensitively() {
        assertThat(CustomCodeValidator.isReserved("health")).isTrue();
        assertThat(CustomCodeValidator.isReserved("METRICS")).isTrue();
        assertThat(CustomCodeValidator.isReserved("V1")).isTrue();
        assertThat(CustomCodeValidator.isReserved("launch-2027")).isFalse();
        assertThat(CustomCodeValidator.isReserved(null)).isFalse();

        assertThat(CustomCodeValidator.isValid("health")).isFalse();
        assertThat(CustomCodeValidator.isValid("HeAlTh")).isFalse();
        assertThat(CustomCodeValidator.isValid("METRICS")).isFalse();
        assertThat(CustomCodeValidator.isValid("v1")).isFalse();
        assertThat(CustomCodeValidator.isValid(null)).isFalse();
    }

    @Test
    void normalizeTrimsAndTreatsBlankAsNull() {
        assertThat(CustomCodeValidator.normalize("  launch-2027  ")).isEqualTo("launch-2027");
        assertThat(CustomCodeValidator.normalize("")).isNull();
        assertThat(CustomCodeValidator.normalize("   ")).isNull();
        assertThat(CustomCodeValidator.normalize(null)).isNull();
    }
}
