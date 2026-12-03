package com.urlshortener.repository.cache;

import java.time.Duration;
import java.util.Optional;

/**
 * Cache contract used by the service layer. Keeping Redis details behind this
 * interface makes the cache replaceable (for example with a local Caffeine
 * cache in tests) and makes cache failures explicitly non-fatal.
 */
public interface CacheStore extends AutoCloseable {

    Optional<String> get(String key);

    void put(String key, String value, Duration ttl);

    void delete(String key);

    boolean ping();

    @Override
    void close();
}
