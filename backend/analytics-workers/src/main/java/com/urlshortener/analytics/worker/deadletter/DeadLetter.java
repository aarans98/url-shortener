package com.urlshortener.analytics.worker.deadletter;

import com.urlshortener.analytics.worker.SourceRecord;

import java.util.Locale;

public record DeadLetter(SourceRecord source, Reason reason, String detail) {

    public enum Reason {
        INVALID_EVENT,
        DB_UNAVAILABLE;

        public String label() {
            return name().toLowerCase(Locale.ROOT);
        }
    }
}
