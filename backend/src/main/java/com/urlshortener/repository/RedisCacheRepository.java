package com.urlshortener.repository;

import com.urlshortener.instrumentation.InstrumentationService;
import com.urlshortener.repository.cache.CacheStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;

import java.time.Duration;
import java.util.Optional;

/**
 * Redis-backed cache.
 *
 * <p>Cache operations are best effort: a Redis outage is logged and treated as a
 * miss so redirects continue to be served from PostgreSQL. This is the
 * cache-aside pattern with graceful degradation.</p>
 */
public final class RedisCacheRepository implements CacheStore {

    private static final Logger LOGGER = LoggerFactory.getLogger(RedisCacheRepository.class);

    private final JedisPool pool;
    private final InstrumentationService instrumentation;

    public RedisCacheRepository(JedisPool pool, InstrumentationService instrumentation) {
        this.pool = pool;
        this.instrumentation = instrumentation;
    }

    @Override
    public Optional<String> get(String key) {
        long start = System.nanoTime();
        Optional<String> value = read(key);
        instrumentation.cacheLookup(
                "get",
                value.isPresent(),
                Duration.ofNanos(Math.max(0, System.nanoTime() - start))
        );
        return value;
    }

    private Optional<String> read(String key) {
        try (Jedis jedis = pool.getResource()) {
            return Optional.ofNullable(jedis.get(key));
        } catch (RuntimeException exception) {
            LOGGER.warn("Redis GET failed for key {}: {}", key, exception.toString());
            instrumentation.cacheFailure("get", exception);
            return Optional.empty();
        }
    }

    @Override
    public void put(String key, String value, Duration ttl) {
        long seconds = ttl.toSeconds();
        if (seconds <= 0) {
            return;
        }
        try (Jedis jedis = pool.getResource()) {
            jedis.setex(key, seconds, value);
        } catch (RuntimeException exception) {
            LOGGER.warn("Redis SETEX failed for key {}: {}", key, exception.toString());
            instrumentation.cacheFailure("put", exception);
        }
    }

    @Override
    public void delete(String key) {
        try (Jedis jedis = pool.getResource()) {
            jedis.del(key);
        } catch (RuntimeException exception) {
            LOGGER.warn("Redis DEL failed for key {}: {}", key, exception.toString());
            instrumentation.cacheFailure("delete", exception);
        }
    }

    @Override
    public boolean ping() {
        try (Jedis jedis = pool.getResource()) {
            return "PONG".equals(jedis.ping());
        } catch (RuntimeException exception) {
            instrumentation.cacheFailure("ping", exception);
            return false;
        }
    }

    @Override
    public void close() {
        pool.close();
    }
}
