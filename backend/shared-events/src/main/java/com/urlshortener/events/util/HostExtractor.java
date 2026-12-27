package com.urlshortener.events.util;

import java.net.URI;
import java.util.Locale;
import java.util.Optional;

public final class HostExtractor {

    private HostExtractor() {
    }

    public static Optional<String> hostOf(String url) {
        try {
            return Optional.ofNullable(URI.create(url).getHost()).map(host -> host.toLowerCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public static boolean isHostOnly(String value) {
        return value != null && !value.isBlank() && !value.matches(".*[/?#:@\\s].*");
    }
}
