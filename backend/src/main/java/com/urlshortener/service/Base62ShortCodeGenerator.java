package com.urlshortener.service;

import java.security.SecureRandom;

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
