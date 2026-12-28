package com.urlshortener.utils;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

public final class BasicAuthPrincipal {

    public static final String ANONYMOUS = "anonymous";

    private BasicAuthPrincipal() {
    }

    public static String resolve(String authorization) {
        if (authorization == null || !authorization.regionMatches(true, 0, "Basic ", 0, 6)) {
            return ANONYMOUS;
        }
        try {
            String decoded = new String(Base64.getDecoder().decode(authorization.substring(6).trim()), StandardCharsets.UTF_8);
            int idx = decoded.indexOf(':');
            String username = idx >= 0 ? decoded.substring(0, idx) : decoded;
            return username.isBlank() ? ANONYMOUS : username;
        } catch (IllegalArgumentException e) {
            return ANONYMOUS;
        }
    }
}
