package com.urlshortener.events.util;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.UUID;

public final class UuidV7 {

    private static final long TIMESTAMP_MASK = 0xFFFF_FFFF_FFFFL;
    private static final long VERSION_7 = 0x7000L;
    private static final long VARIANT_RFC_4122 = 0x8000_0000_0000_0000L;
    private static final long RAND_B_MASK = 0x3FFF_FFFF_FFFF_FFFFL;

    private static final SecureRandom RANDOM = new SecureRandom();

    private UuidV7() {
    }

    public static String generate(Clock clock) {
        long timestamp = clock.millis() & TIMESTAMP_MASK;
        long randA = RANDOM.nextInt(0x1000);
        long randB = RANDOM.nextLong() & RAND_B_MASK;
        long msb = (timestamp << 16) | VERSION_7 | randA;
        long lsb = VARIANT_RFC_4122 | randB;
        return new UUID(msb, lsb).toString();
    }
}
