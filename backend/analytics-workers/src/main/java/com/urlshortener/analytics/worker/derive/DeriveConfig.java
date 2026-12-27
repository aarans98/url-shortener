package com.urlshortener.analytics.worker.derive;

import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.Map;

public record DeriveConfig(LocalTime runAtUtc, int lookbackDays) {

    private static final String ENV_RUN_AT = "ANALYTICS_DERIVE_AT_UTC";
    private static final String ENV_LOOKBACK_DAYS = "ANALYTICS_DERIVE_LOOKBACK_DAYS";
    private static final LocalTime DEFAULT_RUN_AT = LocalTime.of(0, 30);
    private static final int DEFAULT_LOOKBACK_DAYS = 2;
    private static final int MAX_LOOKBACK_DAYS = 30;

    public DeriveConfig {
        if (lookbackDays < 1 || lookbackDays > MAX_LOOKBACK_DAYS) {
            throw new IllegalArgumentException(
                    ENV_LOOKBACK_DAYS + " must be between 1 and " + MAX_LOOKBACK_DAYS);
        }
    }

    public static DeriveConfig fromMap(Map<String, String> env) {
        return new DeriveConfig(runAt(env.get(ENV_RUN_AT)), lookbackDays(env.get(ENV_LOOKBACK_DAYS)));
    }

    private static LocalTime runAt(String value) {
        if (value == null || value.isBlank()) {
            return DEFAULT_RUN_AT;
        }
        try {
            return LocalTime.parse(value.trim());
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException(ENV_RUN_AT + " must be a time such as 00:30", exception);
        }
    }

    private static int lookbackDays(String value) {
        if (value == null || value.isBlank()) {
            return DEFAULT_LOOKBACK_DAYS;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(ENV_LOOKBACK_DAYS + " must be an integer", exception);
        }
    }
}
