package com.urlshortener.service;

import com.urlshortener.cache.CacheKey;
import com.urlshortener.cache.CacheStore;
import com.urlshortener.config.AppConfig;
import com.urlshortener.domain.ShortCode;
import com.urlshortener.domain.ShortCodeGenerator;
import com.urlshortener.domain.UrlRecord;
import com.urlshortener.domain.UrlValidator;
import com.urlshortener.exception.ShortCodeCollisionException;
import com.urlshortener.exception.ShortCodeGenerationException;
import com.urlshortener.repository.UrlPersistence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
        String actualUrl = validator.validateAndNormalize(rawUrl);
        Instant createdAt = clock.instant();
        Instant expiresAt = createdAt.plus(config.urlTtlDays(), ChronoUnit.DAYS);

        for (int attempt = 1; attempt <= config.shortCodeMaxAttempts(); attempt++) {
            String shortCode = codeGenerator.nextCode();
            try {
                persistence.insert(shortCode, actualUrl, createdAt, expiresAt);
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
            }
        }

        throw new ShortCodeGenerationException(
                "Unable to allocate a unique short code after " + config.shortCodeMaxAttempts() + " attempts"
        );
    }

    public Optional<String> resolve(String shortCode) {
        if (!ShortCode.isValid(shortCode)) {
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
