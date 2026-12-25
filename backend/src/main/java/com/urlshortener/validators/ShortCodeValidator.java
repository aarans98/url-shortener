package com.urlshortener.validators;

import java.util.regex.Pattern;

public final class ShortCodeValidator {

    /**
     * Accepts generated codes (4-6 chars) and user-provided custom codes
     * (4-64 chars, starts with alphanumeric, then alphanumeric/_/-).
     * Reserved names are excluded so they cannot shadow app routes.
     */
    private static final Pattern VALID_CODE =
            Pattern.compile("^[0-9A-Za-z][0-9A-Za-z_-]{3,63}$");

    private ShortCodeValidator() {
    }

    /**
     * Reject obviously invalid path values before touching Redis or PostgreSQL.
     * The range is intentionally wider than the configured generation length so
     * codes created before a length change remain resolvable.
     */
    public static boolean isValid(String code) {
        return code != null
                && VALID_CODE.matcher(code).matches()
                && !CustomCodeValidator.isReserved(code);
    }
}
