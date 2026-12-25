package com.urlshortener.validators;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Validates user-provided custom short codes.
 *
 * <p>Rules are intentionally shared with redirect and metrics route
 * normalization so a stored/accepted code is always routable.</p>
 */
public final class CustomCodeValidator {

    public static final int MIN_LENGTH = 4;
    public static final int MAX_LENGTH = 64;

    private static final Pattern VALID_CODE =
            Pattern.compile("^[0-9A-Za-z][0-9A-Za-z_-]{3,63}$");

    private static final Set<String> RESERVED = Set.of(
            "health",
            "metrics",
            "v1"
    );

    private CustomCodeValidator() {
    }

    public static boolean isValid(String code) {
        return code != null
                && VALID_CODE.matcher(code).matches()
                && !isReserved(code);
    }

    public static boolean isReserved(String code) {
        return code != null && RESERVED.contains(code.toLowerCase(Locale.ROOT));
    }

    public static String normalize(String code) {
        if (code == null) {
            return null;
        }
        String trimmed = code.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
