package com.urlshortener.domain;

import com.urlshortener.exception.ApiException;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

/**
 * Validates and normalizes the destination URL. Only absolute HTTP(S) URLs are
 * accepted. This also prevents dangerous values such as {@code javascript:}
 * from ever being stored and later sent in a Location header.
 */
public final class UrlValidator {

    public static final int MAX_URL_LENGTH = 1_024;

    public String validateAndNormalize(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new ApiException(400, "901400", "url", "Missing mandatory field");
        }

        String candidate = rawUrl.trim();
        if (candidate.length() > MAX_URL_LENGTH) {
            throw invalidUrl();
        }

        try {
            URI uri = new URI(candidate);
            String scheme = uri.getScheme();
            if (scheme == null) {
                throw invalidUrl();
            }

            String normalizedScheme = scheme.toLowerCase(Locale.ROOT);
            if (!normalizedScheme.equals("http") && !normalizedScheme.equals("https")) {
                throw invalidUrl();
            }
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                throw invalidUrl();
            }
            if (uri.getRawUserInfo() != null) {
                // Credentials in URLs tend to leak through logs and redirects.
                throw invalidUrl();
            }

            // Keep the stored value canonical and satisfy the lowercase
            // database check even when the caller used HTTPS://.
            int schemeSeparator = candidate.indexOf("://");
            return normalizedScheme + candidate.substring(schemeSeparator);
        } catch (URISyntaxException exception) {
            throw invalidUrl();
        }
    }

    private static ApiException invalidUrl() {
        return new ApiException(400, "900400", "url", "Invalid url format");
    }
}
