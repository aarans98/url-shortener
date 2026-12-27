package com.urlshortener.events.util;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.LocalDate;
import java.util.HexFormat;

public final class VisitorHasher {

    private static final String ALGORITHM = "HmacSHA256";

    private final SecretKeySpec key;

    public VisitorHasher(byte[] secret) {
        this.key = new SecretKeySpec(secret, ALGORITHM);
    }

    public String hash(String ip, String userAgent, LocalDate salt) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            byte[] digest = mac.doFinal((salt + "|" + ip + "|" + userAgent).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 unavailable", e);
        }
    }
}
