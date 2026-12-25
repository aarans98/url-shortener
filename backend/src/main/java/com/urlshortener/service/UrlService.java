package com.urlshortener.service;

import com.urlshortener.contracts.GenerateUrlRequest;
import com.urlshortener.AppConfig;
import com.urlshortener.exception.IdempotencyConflictException;
import com.urlshortener.model.IdempotencyRecord;
import com.urlshortener.exception.ShortCodeCollisionException;
import com.urlshortener.exception.ShortCodeGenerationException;
import com.urlshortener.model.UrlRecord;
import com.urlshortener.repository.UrlRepository;
import com.urlshortener.repository.cache.CacheKey;
import com.urlshortener.repository.cache.CacheStore;
import com.urlshortener.utils.ErrorUtils;
import com.urlshortener.validators.ShortCodeValidator;
import com.urlshortener.validators.UrlValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;

/**
 * Application service for creating and resolving short links.
 *
 * <p>Write path: validate -> generate code -> insert -> populate cache.
 * Read path: validate -> Redis -> PostgreSQL -> populate cache -> redirect.</p>
 */
public final class UrlService {

    private static final Logger LOGGER = LoggerFactory.getLogger(UrlService.class);

    private final UrlRepository persistence;
    private final CacheStore cache;
    private final ShortCodeGenerator codeGenerator;
    private final UrlValidator validator;
    private final AppConfig config;
    private final Clock clock;

    public UrlService(
            UrlRepository persistence,
            CacheStore cache,
            ShortCodeGenerator codeGenerator,
            UrlValidator validator,
            AppConfig config,
            Clock clock
    ) {
        this.persistence = persistence;
        this.cache = cache;
        this.codeGenerator = codeGenerator;
        this.validator = validator;
        this.config = config;
        this.clock = clock;
    }

    public String generate(GenerateUrlRequest request, String principal, String idempotencyKey) {
        String actualUrl = validator.validateAndNormalize(request.url());
        String customCode = request.customCode();
        String normalizedPrincipal = normalizePrincipal(principal);
        String requestHash = hashRequest(canonicalRequest(actualUrl, request));

        if (idempotencyKey != null) {
            Optional<IdempotencyRecord> existing = persistence.findIdempotency(normalizedPrincipal, idempotencyKey);
            if (existing.isPresent()) {
                return existingShortUrl(existing.get(), requestHash);
            }
        }

        Instant createdAt = clock.instant();
        Instant expiresAt = resolveExpiry(request.expiresAt(), createdAt);
        Duration ttl = Duration.between(createdAt, expiresAt);
        int maxAttempts = customCode == null ? config.shortCodeMaxAttempts() : 1;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            String shortCode = customCode == null ? codeGenerator.nextCode() : customCode;
            try {
                Optional<String> existing = persist(
                        normalizedPrincipal,
                        idempotencyKey,
                        requestHash,
                        shortCode,
                        actualUrl,
                        createdAt,
                        expiresAt
                );
                if (existing.isPresent()) {
                    return shortUrl(existing.get());
                }
                cache.put(CacheKey.forShortCode(shortCode), actualUrl, ttl);
                LOGGER.info("Created short code {} expiring at {}", shortCode, expiresAt);
                return shortUrl(shortCode);
            } catch (ShortCodeCollisionException exception) {
                if (customCode != null) {
                    throw ErrorUtils.customShortCodeTaken(exception);
                }
                LOGGER.warn("Short code collision on attempt {}/{} for {}; retrying",
                        attempt, maxAttempts, shortCode);
            } catch (IdempotencyConflictException exception) {
                LOGGER.warn("Idempotency conflict", exception);
                throw ErrorUtils.idempotencyConflict(exception);
            }
        }

        throw new ShortCodeGenerationException(
                "Unable to allocate a unique short code after " + maxAttempts + " attempts"
        );
    }

    private Instant resolveExpiry(Long requestedEpochSeconds, Instant createdAt) {
        if (requestedEpochSeconds != null) {
            return Instant.ofEpochSecond(requestedEpochSeconds);
        }
        return createdAt.plus(Duration.ofDays(config.urlTtlDays()));
    }

    /** Inserts a new code; returns the existing code when the idempotency key was already used. */
    private Optional<String> persist(
            String principal,
            String idempotencyKey,
            String requestHash,
            String shortCode,
            String actualUrl,
            Instant createdAt,
            Instant expiresAt
    ) {
        if (idempotencyKey == null) {
            persistence.insert(shortCode, actualUrl, createdAt, expiresAt);
            return Optional.empty();
        }
        return persistence.insertIdempotent(
                principal,
                idempotencyKey,
                requestHash,
                shortCode,
                actualUrl,
                createdAt,
                expiresAt
        );
    }

    private String existingShortUrl(IdempotencyRecord record, String requestHash) {
        if (!record.requestHash().equals(requestHash)) {
            throw ErrorUtils.idempotencyConflict();
        }
        return shortUrl(record.shortCode());
    }

    private String shortUrl(String shortCode) {
        return config.publicBaseUrl() + "/" + shortCode;
    }

    static String normalizePrincipal(String principal) {
        return (principal == null || principal.isBlank()) ? "anonymous" : principal;
    }

    /** Default requests keep the URL-only hash so idempotency keys stored before custom options still replay. */
    private static String canonicalRequest(String actualUrl, GenerateUrlRequest request) {
        if (request.customCode() == null && request.expiresAt() == null) {
            return actualUrl;
        }
        String customCode = request.customCode() == null ? "" : request.customCode();
        String expiresAt = request.expiresAt() == null ? "" : request.expiresAt().toString();
        return customCode + "\n" + expiresAt + "\n" + actualUrl;
    }

    private static String hashRequest(String canonical) {
        try {
            return hashRequest(canonical, "SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    static String hashRequest(String canonical, String algorithm) throws NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance(algorithm);
        byte[] bytes = digest.digest(canonical.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(bytes);
    }

    public Optional<String> resolve(String shortCode) {
        if (!ShortCodeValidator.isValid(shortCode)) {
            return Optional.empty();
        }

        String cacheKey = CacheKey.forShortCode(shortCode);
        Optional<String> cachedUrl = cache.get(cacheKey);
        if (cachedUrl.isPresent()) {
            return cachedUrl;
        }

        Optional<UrlRecord> record = persistence.findActiveByShortCode(shortCode);
        if (record.isEmpty()) {
            return Optional.empty();
        }

        UrlRecord url = record.get();
        Duration remainingTtl = Duration.between(clock.instant(), url.expiresAt());
        if (!remainingTtl.isNegative() && !remainingTtl.isZero()) {
            cache.put(cacheKey, url.actualUrl(), remainingTtl);
        }
        return Optional.of(url.actualUrl());
    }
}