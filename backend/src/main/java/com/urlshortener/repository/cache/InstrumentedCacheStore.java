package com.urlshortener.repository.cache;

import com.urlshortener.metrics.InstrumentationService;

import java.time.Duration;
import java.util.Objects;
import java.util.Optional;

/**
 * Records cache hit/miss and lookup latency around a real {@link CacheStore}.
 *
 * <p>Failure counters live in {@link RedisCacheStore} instead: only that class
 * sees the swallowed Redis exception, and a decorator cannot distinguish a
 * Redis failure from an ordinary miss once the delegate has returned
 * {@link Optional#empty()}.</p>
 */
public final class InstrumentedCacheStore implements CacheStore {

    private final CacheStore delegate;
    private final InstrumentationService instrumentation;

    public InstrumentedCacheStore(CacheStore delegate, InstrumentationService instrumentation) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.instrumentation = Objects.requireNonNull(instrumentation, "instrumentation");
    }

    @Override
    public Optional<String> get(String key) {
        long start = System.nanoTime();
        Optional<String> value = delegate.get(key);
        instrumentation.cacheLookup(
                "get",
                value.isPresent(),
                Duration.ofNanos(Math.max(0, System.nanoTime() - start))
        );
        return value;
    }

    @Override
    public void put(String key, String value, Duration ttl) {
        delegate.put(key, value, ttl);
    }

    @Override
    public void delete(String key) {
        delegate.delete(key);
    }

    @Override
    public boolean ping() {
        return delegate.ping();
    }

    @Override
    public void close() {
        delegate.close();
    }
}
