package com.urlshortener.events.util;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class UuidV7Test {

    private static final long MILLIS = 1_700_000_000_123L;
    private static final Clock FIXED = Clock.fixed(Instant.ofEpochMilli(MILLIS), ZoneOffset.UTC);

    @Test
    void setsVersionSevenAndRfcVariant() {
        UUID id = UUID.fromString(UuidV7.generate(FIXED));

        assertThat(id.version()).isEqualTo(7);
        assertThat(id.variant()).isEqualTo(2);
    }

    @Test
    void encodesClockMillisInLeadingBits() {
        UUID id = UUID.fromString(UuidV7.generate(FIXED));

        assertThat(id.getMostSignificantBits() >>> 16).isEqualTo(MILLIS);
    }

    @Test
    void formatsAsLowercaseCanonicalString() {
        String id = UuidV7.generate(FIXED);

        assertThat(id).matches("[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}");
    }

    @Test
    void generatesDistinctIdsForSameInstant() {
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < 10_000; i++) {
            ids.add(UuidV7.generate(FIXED));
        }

        assertThat(ids).hasSize(10_000);
    }
}
