package com.urlshortener.repository.cache;

import java.time.Duration;
import java.util.Optional;

public interface CacheStore extends AutoCloseable {

    Optional<String> get(String key);

    void put(String key, String value, Duration ttl);

    void delete(String key);

    boolean ping();

    @Override
    void close();
}
