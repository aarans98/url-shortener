package com.urlshortener.service;

import java.security.SecureRandom;

/**
 * Generates cryptographically random Base62 codes. Random codes avoid exposing
 * sequential database ids and make enumeration impractical.
 *
 * <p>At the default length of 6 there are 62^6 = 56.8 billion possible values.
 * Collisions are still possible at high volume, so the database unique index is
 * the source of truth and the service retries on a collision.</p>
 */
public final class Base62ShortCodeGenerator implements ShortCodeGenerator {

    public static final String ALPHABET =
            "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";

    private final SecureRandom random = new SecureRandom();
    private final int length;

    public Base62ShortCodeGenerator(int length) {
        if (length < 4 || length > 6) {
            throw new IllegalArgumentException("Short code length must be between 4 and 6");
        }
        this.length = length;
    }

    @Override
    public String nextCode() {
        char[] code = new char[length];
        for (int index = 0; index < length; index++) {
            code[index] = ALPHABET.charAt(random.nextInt(ALPHABET.length()));
        }
        return new String(code);
    }
}
