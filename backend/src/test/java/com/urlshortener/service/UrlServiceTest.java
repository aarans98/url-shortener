package com.urlshortener.service;

import com.urlshortener.contracts.GenerateUrlRequest;
import com.urlshortener.AppConfig;
import com.urlshortener.exception.ApiException;
import com.urlshortener.exception.ShortCodeGenerationException;
import com.urlshortener.repository.UrlRepository;
import com.urlshortener.repository.cache.CacheKey;
import com.urlshortener.repository.cache.CacheStore;
import com.urlshortener.validators.UrlValidator;
import org.jdbi.v3.core.Jdbi;
import org.jdbi.v3.sqlobject.SqlObjectPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UrlServiceTest {

    private static final String BASE_URL = "https://sho.rt";

    private UrlRepository persistence;
    private RecordingCache cache;
    private AppConfig config;

    @BeforeEach
    void setUp() {
        Jdbi jdbi = Jdbi.create(
                "jdbc:h2:mem:url-service;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
                "sa",
                ""
        ).installPlugin(new SqlObjectPlugin());

        jdbi.useHandle(handle -> {
            handle.execute("DROP TABLE IF EXISTS url_generation_idempotency");
            handle.execute("DROP TABLE IF EXISTS urls");
            handle.execute("""
                    CREATE TABLE urls (
                        id BIGSERIAL PRIMARY KEY,
                        short_code VARCHAR(64) NOT NULL UNIQUE,
                        actual_url VARCHAR(1024) NOT NULL,
                        created_at TIMESTAMP WITH TIME ZONE NOT NULL,
                        expires_at TIMESTAMP WITH TIME ZONE NOT NULL
                    )
                    """);
            handle.execute("""
                    CREATE TABLE url_generation_idempotency (
                        principal VARCHAR(128) NOT NULL,
                        idempotency_key VARCHAR(128) NOT NULL,
                        request_hash VARCHAR(64) NOT NULL,
                        short_code VARCHAR(64) NOT NULL,
                        created_at TIMESTAMP WITH TIME ZONE NOT NULL,
                        CONSTRAINT pk_url_generation_idempotency PRIMARY KEY (principal, idempotency_key)
                    )
                    """);
        });

        persistence = new UrlRepository(jdbi);
        cache = new RecordingCache();
        config = config(3);
    }

    @Test
    void generatesAShortUrlAndPopulatesTheCache() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        AtomicInteger counter = new AtomicInteger();
        ShortCodeGenerator generator = () -> String.format("C%05d", counter.incrementAndGet());

        UrlService service = new UrlService(
                persistence,
                cache,
                generator,
                new UrlValidator(),
                config,
                Clock.fixed(now, ZoneOffset.UTC)
        );

        String shortUrl = service.generate(request(" https://example.com/a/long/path "), "anonymous", null);

        assertThat(shortUrl).isEqualTo(BASE_URL + "/C00001");
        assertThat(cache.values).containsEntry(CacheKey.forShortCode("C00001"), "https://example.com/a/long/path");
        assertThat(cache.lastTtl).isEqualTo(Duration.ofDays(30));
        assertThat(persistence.findActiveByShortCode("C00001")).isPresent();
    }

    @Test
    void reusesTheSameCodeForTheSameIdempotencyKeyAndRequest() {
        UrlService service = service(new ShortCodeGenerator() {
            private final AtomicInteger counter = new AtomicInteger();
            @Override public String nextCode() { return String.format("I%05d", counter.incrementAndGet()); }
        });

        String first = service.generate(request("https://example.com/same"), "admin", "idem-1");
        String second = service.generate(request("https://example.com/same"), "admin", "idem-1");

        assertThat(first).isEqualTo(second).isEqualTo(BASE_URL + "/I00001");
        assertThat(persistence.findActiveByShortCode("I00001")).isPresent();
        assertThat(persistence.findActiveByShortCode("I00002")).isEmpty();
    }

    @Test
    void rejectsIdempotencyKeyReuseWithDifferentRequest() {
        UrlService service = service(new ShortCodeGenerator() {
            private final AtomicInteger counter = new AtomicInteger();
            @Override public String nextCode() { return String.format("J%05d", counter.incrementAndGet()); }
        });

        service.generate(request("https://example.com/one"), "admin", "idem-2");

        assertThatThrownBy(() -> service.generate(request("https://example.com/two"), "admin", "idem-2"))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).status()).isEqualTo(409));
    }

    @Test
    void mapsAnIdempotencyConflictRaisedDuringInsertToA409AndKeepsTheCause() {
        // Simulate the race window between the pre-check and the insert: the key
        // is claimed for a different request while the code is being generated.
        ShortCodeGenerator racingGenerator = () -> {
            persistence.insertIdempotent(
                    "admin",
                    "idem-race",
                    "different-request-hash",
                    "RACE01",
                    "https://example.com/other",
                    Instant.now(),
                    Instant.now().plus(Duration.ofDays(1))
            );
            return "RACE02";
        };
        UrlService service = service(racingGenerator);

        assertThatThrownBy(() -> service.generate(request("https://example.com/one"), "admin", "idem-race"))
                .isInstanceOf(ApiException.class)
                .hasCauseInstanceOf(com.urlshortener.exception.IdempotencyConflictException.class)
                .satisfies(e -> assertThat(((ApiException) e).status()).isEqualTo(409));
    }

    @Test
    void treatsNullPrincipalsAsAnonymousForIdempotency() {
        UrlService service = service(() -> "Null01");

        service.generate(request("https://example.com/null"), null, "idem-null");

        assertThat(persistence.findIdempotency("anonymous", "idem-null")).isPresent();
    }

    @Test
    void treatsBlankPrincipalsAsAnonymousForIdempotency() {
        UrlService service = service(() -> "Blnk01");

        service.generate(request("https://example.com/blank"), "   ", "idem-blank");

        assertThat(persistence.findIdempotency("anonymous", "idem-blank")).isPresent();
    }

    @Test
    void retriesWithAFreshCodeWhenAnIdempotentInsertCollides() {
        Instant now = Instant.now();
        persistence.insert("AAAAAA", "https://example.com/taken", now, now.plus(Duration.ofDays(1)));
        ArrayDeque<String> codes = new ArrayDeque<>(java.util.List.of("AAAAAA", "BBBBBB"));

        UrlService service = service(codes::removeFirst);

        String shortUrl = service.generate(request("https://example.com/new"), "admin", "idem-collision");

        assertThat(shortUrl).isEqualTo(BASE_URL + "/BBBBBB");
        assertThat(persistence.findIdempotency("admin", "idem-collision")).isPresent();
        assertThat(persistence.findActiveByShortCode("BBBBBB")).isPresent();
    }

    @Test
    void retriesAfterAShortCodeCollision() {
        Instant now = Instant.now();
        persistence.insert("AAAAAA", "https://example.com/old", now, now.plus(Duration.ofDays(1)));
        ArrayDeque<String> codes = new ArrayDeque<>(java.util.List.of("AAAAAA", "BBBBBB"));

        UrlService service = service(codes::removeFirst);

        String shortUrl = service.generate(request("https://example.com/new"), "anonymous", null);

        assertThat(shortUrl).isEqualTo(BASE_URL + "/BBBBBB");
        assertThat(persistence.findActiveByShortCode("BBBBBB")).isPresent();
    }

    @Test
    void failsAfterAllCollisionAttempts() {
        Instant now = Instant.now();
        persistence.insert("AAAAAA", "https://example.com/old", now, now.plus(Duration.ofDays(1)));

        UrlService service = service(() -> "AAAAAA");

        assertThatThrownBy(() -> service.generate(request("https://example.com/new"), "anonymous", null))
                .isInstanceOf(ShortCodeGenerationException.class)
                .hasMessageContaining("after 3 attempts");
    }

    @Test
    void rejectsInvalidDestinationUrls() {
        UrlService service = service(() -> "AAAAAA");

        assertThatThrownBy(() -> service.generate(request("ftp://example.com"), "anonymous", null))
                .hasMessageContaining("Invalid url format");
    }

    @Test
    void usesTheCustomCodeWithoutCallingTheGenerator() {
        UrlService service = service(() -> {
            throw new AssertionError("generator must not run for a custom code");
        });

        String shortUrl = service.generate(request("https://example.com/custom", "my-code_1", null), "admin", null);

        assertThat(shortUrl).isEqualTo(BASE_URL + "/my-code_1");
        assertThat(persistence.findActiveByShortCode("my-code_1")).isPresent();
    }

    @Test
    void returns409WithoutRetryingWhenTheCustomCodeIsTaken() {
        Instant now = Instant.now();
        persistence.insert("taken1", "https://example.com/old", now, now.plus(Duration.ofDays(1)));
        AtomicInteger generatorCalls = new AtomicInteger();
        UrlService service = service(() -> {
            generatorCalls.incrementAndGet();
            return "GEN001";
        });

        assertThatThrownBy(() -> service.generate(request("https://example.com/new", "taken1", null), "admin", null))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> {
                    assertThat(((ApiException) e).status()).isEqualTo(409);
                    assertThat(((ApiException) e).code()).isEqualTo("900409");
                });
        assertThat(generatorCalls).hasValue(0);
    }

    @Test
    void usesTheRequestedExpiryForTheRowAndTheCacheTtl() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        long expiresAtEpoch = now.plus(Duration.ofHours(2)).getEpochSecond();
        UrlService service = service(() -> "AAAAAA", Clock.fixed(now, ZoneOffset.UTC));

        service.generate(request("https://example.com/expiry", null, expiresAtEpoch), "admin", null);

        assertThat(cache.lastTtl).isEqualTo(Duration.ofHours(2));
        assertThat(persistence.findActiveByShortCode("AAAAAA"))
                .hasValueSatisfying(record -> assertThat(record.expiresAt().getEpochSecond()).isEqualTo(expiresAtEpoch));
    }

    @Test
    void appliesCustomCodeAndCustomExpiryTogether() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        long expiresAtEpoch = now.plus(Duration.ofHours(3)).getEpochSecond();
        UrlService service = service(() -> "AAAAAA", Clock.fixed(now, ZoneOffset.UTC));

        String shortUrl = service.generate(
                request("https://example.com/both", "both-1", expiresAtEpoch), "admin", null);

        assertThat(shortUrl).isEqualTo(BASE_URL + "/both-1");
        assertThat(cache.values).containsEntry(CacheKey.forShortCode("both-1"), "https://example.com/both");
        assertThat(cache.lastTtl).isEqualTo(Duration.ofHours(3));
    }

    @Test
    void replaysTheSameCustomCodeForTheSameIdempotencyKeyAndOptions() {
        UrlService service = service(() -> "AAAAAA");

        String first = service.generate(request("https://example.com/r", "replay-1", null), "admin", "idem-custom");
        String second = service.generate(request("https://example.com/r", "replay-1", null), "admin", "idem-custom");

        assertThat(second).isEqualTo(first).isEqualTo(BASE_URL + "/replay-1");
    }

    @Test
    void rejectsIdempotencyKeyReuseWhenTheCustomCodeDiffers() {
        UrlService service = service(() -> "AAAAAA");
        service.generate(request("https://example.com/r", "first-1", null), "admin", "idem-diff");

        assertThatThrownBy(() -> service.generate(request("https://example.com/r", "second-1", null), "admin", "idem-diff"))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).status()).isEqualTo(409));
    }

    @Test
    void resolvesCustomCodesOfMaximumLengthAndWithHyphenAndUnderscore() {
        Instant now = Instant.now();
        String longCode = "a" + "b".repeat(63);
        persistence.insert(longCode, "https://example.com/long", now, now.plus(Duration.ofDays(1)));
        persistence.insert("a-b_c", "https://example.com/mixed", now, now.plus(Duration.ofDays(1)));
        UrlService service = service(() -> "AAAAAA");

        assertThat(service.resolve(longCode)).contains("https://example.com/long");
        assertThat(service.resolve("a-b_c")).contains("https://example.com/mixed");
    }

    @Test
    void returnsEmptyForAnExpiredCustomLink() {
        Instant expiresAt = Instant.now().minus(Duration.ofHours(1));
        persistence.insert("gone-1", "https://example.com/gone", expiresAt.minus(Duration.ofDays(1)), expiresAt);
        UrlService service = service(() -> "AAAAAA");

        assertThat(service.resolve("gone-1")).isEmpty();
    }

    @Test
    void resolvesFromCacheWithoutTouchingTheDatabase() {
        cache.values.put(CacheKey.forShortCode("CaChE1"), "https://cached.example.com");
        UrlService service = service(() -> "AAAAAA");

        Optional<String> destination = service.resolve("CaChE1");

        assertThat(destination).contains("https://cached.example.com");
        assertThat(cache.gets).isEqualTo(1);
        assertThat(cache.puts).isZero();
    }

    @Test
    void resolvesFromTheDatabaseAndPopulatesTheCache() {
        Instant now = Instant.now();
        persistence.insert("DbHit1", "https://db.example.com", now, now.plus(Duration.ofDays(2)));

        UrlService service = service(() -> "AAAAAA");
        Optional<String> destination = service.resolve("DbHit1");

        assertThat(destination).contains("https://db.example.com");
        assertThat(cache.values).containsEntry(CacheKey.forShortCode("DbHit1"), "https://db.example.com");
        assertThat(cache.lastTtl).isPositive();
    }

    @Test
    void returnsEmptyForInvalidUnknownAndExpiredCodes() {
        UrlService service = service(() -> "AAAAAA");

        assertThat(service.resolve(null)).isEmpty();
        assertThat(service.resolve("abc")).isEmpty();
        assertThat(service.resolve("Unknown!")).isEmpty();
        assertThat(cache.gets).isZero();
    }

    @Test
    void returnsTheDestinationButSkipsCachingWhenTheRecordExpiresImmediately() {
        Instant expiresAt = Instant.now()
                .truncatedTo(ChronoUnit.MICROS)
                .plus(Duration.ofHours(1));
        persistence.insert("Zero00", "https://expiring.example.com", expiresAt.minus(Duration.ofDays(1)), expiresAt);

        UrlService service = new UrlService(
                persistence,
                cache,
                () -> "AAAAAA",
                new UrlValidator(),
                config,
                Clock.fixed(expiresAt, ZoneOffset.UTC)
        );

        assertThat(service.resolve("Zero00")).contains("https://expiring.example.com");
        assertThat(cache.puts).isZero();
    }

    @Test
    void returnsTheDestinationButSkipsCachingForAnAlreadyExpiredRecord() {
        Instant expiresAt = Instant.now().plus(Duration.ofHours(1));
        persistence.insert("Late00", "https://late.example.com", expiresAt.minus(Duration.ofDays(1)), expiresAt);

        UrlService service = new UrlService(
                persistence,
                cache,
                () -> "AAAAAA",
                new UrlValidator(),
                config,
                Clock.fixed(expiresAt.plus(Duration.ofMinutes(1)), ZoneOffset.UTC)
        );

        assertThat(service.resolve("Late00")).contains("https://late.example.com");
        assertThat(cache.puts).isZero();
    }

    private UrlService service(ShortCodeGenerator generator) {
        return service(generator, Clock.systemUTC());
    }

    private UrlService service(ShortCodeGenerator generator, Clock clock) {
        return new UrlService(
                persistence,
                cache,
                generator,
                new UrlValidator(),
                config,
                clock
        );
    }

    private static GenerateUrlRequest request(String url) {
        return new GenerateUrlRequest(url);
    }

    private static GenerateUrlRequest request(String url, String customCode, Long expiresAt) {
        return new GenerateUrlRequest(url, customCode, expiresAt);
    }

    private static AppConfig config(int maxAttempts) {
        return new AppConfig(
                8080,
                "jdbc:h2:mem:url-service",
                "sa",
                "",
                2,
                "localhost",
                6379,
                "",
                200,
                "admin",
                "secret",
                BASE_URL,
                30,
                "http://localhost:3000",
                false,
                60,
                1_000,
                6,
                maxAttempts
        );
    }

    private static final class RecordingCache implements CacheStore {

        private final Map<String, String> values = new HashMap<>();
        private int gets;
        private int puts;
        private Duration lastTtl;

        @Override
        public Optional<String> get(String key) {
            gets++;
            return Optional.ofNullable(values.get(key));
        }

        @Override
        public void put(String key, String value, Duration ttl) {
            puts++;
            lastTtl = ttl;
            values.put(key, value);
        }

        @Override
        public void delete(String key) {
            values.remove(key);
        }

        @Override
        public boolean ping() {
            return true;
        }

        @Override
        public void close() {
            values.clear();
        }
    }
}