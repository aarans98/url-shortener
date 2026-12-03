package com.urlshortener.service;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class Base62ShortCodeGeneratorTest {

    @Test
    void generatesConfiguredLengthBase62Codes() {
        Base62ShortCodeGenerator generator = new Base62ShortCodeGenerator(6);
        Set<String> seen = new HashSet<>();

        for (int index = 0; index < 10_000; index++) {
            String code = generator.nextCode();
            assertThat(code).hasSize(6);
            assertThat(code).matches("^[0-9A-Za-z]{6}$");
            seen.add(code);
        }

        // A collision in 10k draws from 56.8B values is vanishingly unlikely.
        assertThat(seen).hasSize(10_000);
    }

    @Test
    void rejectsInvalidLengths() {
        assertThatThrownBy(() -> new Base62ShortCodeGenerator(3))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Base62ShortCodeGenerator(7))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
