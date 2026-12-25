package com.urlshortener.validators;

import com.urlshortener.utils.ErrorUtils;
import spark.utils.StringUtils;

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
        String candidate = requirePresent(rawUrl);
        requireMaxLength(candidate);

        URI uri = parse(candidate);
        String scheme = requireHttpScheme(uri);
        requireHost(uri);
        requireNoUserInfo(uri);

        return withNormalizedScheme(candidate, scheme);
    }

    private static String requirePresent(String rawUrl) {
        if (StringUtils.isBlank(rawUrl)) {
            throw ErrorUtils.missingMandatoryField();
        }
        return rawUrl.trim();
    }

    private static void requireMaxLength(String candidate) {
        if (candidate.length() > MAX_URL_LENGTH) {
            throw ErrorUtils.invalidUrlFormat();
        }
    }

    private static URI parse(String candidate) {
        try {
            return new URI(candidate);
        } catch (URISyntaxException exception) {
            throw ErrorUtils.invalidUrlFormat(exception);
        }
    }

    private static String requireHttpScheme(URI uri) {
        String scheme = uri.getScheme();
        if (scheme == null) {
            throw ErrorUtils.invalidUrlFormat();
        }

        String normalized = scheme.toLowerCase(Locale.ROOT);
        if (!normalized.equals("http") && !normalized.equals("https")) {
            throw ErrorUtils.invalidUrlFormat();
        }
        return normalized;
    }

    private static void requireHost(URI uri) {
        if (StringUtils.isBlank(uri.getHost())) {
            throw ErrorUtils.invalidUrlFormat();
        }
    }

    private static void requireNoUserInfo(URI uri) {
        // Credentials in URLs tend to leak through logs and redirects.
        if (uri.getRawUserInfo() != null) {
            throw ErrorUtils.invalidUrlFormat();
        }
    }

    private static String withNormalizedScheme(String candidate, String scheme) {
        // Keep the stored value canonical and satisfy the lowercase database
        // check even when the caller used HTTPS://.
        return scheme + candidate.substring(candidate.indexOf("://"));
    }
}
