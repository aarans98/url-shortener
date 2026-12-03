package com.urlshortener.validator;

import java.util.regex.Pattern;

public final class ShortCodeValidator {

    private static final Pattern VALID_CODE = Pattern.compile("^[0-9A-Za-z]{4,6}$");

    private ShortCodeValidator() {
    }

    /**
     * Reject obviously invalid path values before touching Redis or PostgreSQL.
     * The range is intentionally wider than the configured generation length so
     * codes created before a length change remain resolvable.
     */
    public static boolean isValid(String code) {
        return code != null && VALID_CODE.matcher(code).matches();
    }
}
