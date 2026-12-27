package com.urlshortener.validators;

import java.util.regex.Pattern;

public final class ShortCodeValidator {

    private static final Pattern VALID_CODE =
            Pattern.compile("^[0-9A-Za-z][0-9A-Za-z_-]{3,63}$");

    private ShortCodeValidator() {
    }

    public static boolean isValid(String code) {
        return code != null
                && VALID_CODE.matcher(code).matches()
                && !CustomCodeValidator.isReserved(code);
    }
}
