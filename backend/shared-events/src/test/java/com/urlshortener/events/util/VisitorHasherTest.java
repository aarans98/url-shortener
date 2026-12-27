package com.urlshortener.events.util;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class VisitorHasherTest {

    private final VisitorHasher hasher = new VisitorHasher("test-secret".getBytes(StandardCharsets.UTF_8));

    @Test
    void hash_returnsSameValue_forSameInputAndSalt() {
        LocalDate salt = LocalDate.of(2026, 12, 27);

        assertThat(hasher.hash("203.0.113.7", "Mozilla/5.0", salt))
                .isEqualTo(hasher.hash("203.0.113.7", "Mozilla/5.0", salt));
    }

    @Test
    void hash_returnsDifferentValue_whenDailySaltRotates() {
        assertThat(hasher.hash("203.0.113.7", "Mozilla/5.0", LocalDate.of(2026, 12, 27)))
                .isNotEqualTo(hasher.hash("203.0.113.7", "Mozilla/5.0", LocalDate.of(2026, 12, 28)));
    }

    @Test
    void hash_returnsDifferentValue_whenSecretDiffers() {
        VisitorHasher other = new VisitorHasher("other-secret".getBytes(StandardCharsets.UTF_8));
        LocalDate salt = LocalDate.of(2026, 12, 27);

        assertThat(hasher.hash("203.0.113.7", "Mozilla/5.0", salt))
                .isNotEqualTo(other.hash("203.0.113.7", "Mozilla/5.0", salt));
    }

    @Test
    void hash_returnsSixtyFourLowercaseHexChars() {
        assertThat(hasher.hash("203.0.113.7", "Mozilla/5.0", LocalDate.of(2026, 12, 27)))
                .matches("[0-9a-f]{64}");
    }
}
