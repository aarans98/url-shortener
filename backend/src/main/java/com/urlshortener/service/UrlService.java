package com.urlshortener.service;

import com.urlshortener.config.AppConfig;
import com.urlshortener.model.IdempotencyConflictException;
import com.urlshortener.model.IdempotencyRecord;
import com.urlshortener.model.ShortCodeCollisionException;
import com.urlshortener.model.ShortCodeGenerationException;
import com.urlshortener.model.UrlRecord;
import com.urlshortener.repository.UrlPersistence;
import com.urlshortener.repository.cache.CacheKey;
import com.urlshortener.repository.cache.CacheStore;
import com.urlshortener.util.ErrorUtils;
import com.urlshortener.validator.ShortCodeValidator;
import com.urlshortener.validator.UrlValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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

    private final UrlPersistence persistence;
    private final CacheStore cache;
    private final ShortCodeGenerator codeGenerator;
    private final UrlValidator validator;
    private final AppConfig config;
    private final Clock clock;

    public UrlService(
            UrlPersistence persistence,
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

    public String generate(String rawUrl) {
        return generate(rawUrl, "anonymous", null);
    }

    public String generate(String rawUrl, String principal, String idempotencyKey) {
        String actualUrl = validator.validateAndNormalize(rawUrl);
        Instant createdAt = clock.instant();
        Instant expiresAt = createdAt.plus(config.urlTtlDays(), ChronoUnit.DAYS);
        String normalizedPrincipal = (principal == null || principal.isBlank()) ? "anonymous" : principal;
        String requestHash = hashRequest(actualUrl);

        if (idempotencyKey != null) {
            Optional<IdempotencyRecord> existing = persistence.findIdempotency(normalizedPrincipal, idempotencyKey);
            if (existing.isPresent()) {
                return existingShortUrl(existing.get(), requestHash);
            }
        }

        for (int attempt = 1; attempt <= config.shortCodeMaxAttempts(); attempt++) {
            String shortCode = codeGenerator.nextCode();
            try {
                if (idempotencyKey == null) {
                    persistence.insert(shortCode, actualUrl, createdAt, expiresAt);
                } else {
                    Optional<String> existing = persistence.insertIdempotent(
                            normalizedPrincipal,
                            idempotencyKey,
                            requestHash,
                            shortCode,
                            actualUrl,
                            createdAt,
                            expiresAt
                    );
                    if (existing.isPresent()) {
                        return config.publicBaseUrl() + "/" + existing.get();
                    }
                }
                cache.put(
                        CacheKey.forShortCode(shortCode),
                        actualUrl,
                        Duration.between(createdAt, expiresAt)
                );
                LOGGER.info("Created short code {} expiring at {}", shortCode, expiresAt);
                return config.publicBaseUrl() + "/" + shortCode;
            } catch (ShortCodeCollisionException exception) {
                LOGGER.warn("Short code collision on attempt {}/{} for {}; retrying",
                        attempt, config.shortCodeMaxAttempts(), shortCode);
            } catch (IdempotencyConflictException exception) {
                LOGGER.warn("Idempotency conflict", exception);
                throw ErrorUtils.idempotencyConflict(exception);
            }
        }

        throw new ShortCodeGenerationException(
                "Unable to allocate a unique short code after " + config.shortCodeMaxAttempts() + " attempts"
        );
    }

    private String existingShortUrl(IdempotencyRecord record, String requestHash) {
        if (!record.requestHash().equals(requestHash)) {
            throw ErrorUtils.idempotencyConflict();
        }
        return config.publicBaseUrl() + "/" + record.shortCode();
    }

    private static String hashRequest(String actualUrl) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(actualUrl.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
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
