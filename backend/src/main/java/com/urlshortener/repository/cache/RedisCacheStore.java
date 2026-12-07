package com.urlshortener.repository.cache;

import com.urlshortener.config.AppConfig;
import com.urlshortener.metrics.InstrumentationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.JedisPoolConfig;

import java.time.Duration;
import java.util.Optional;

/**
 * Redis-backed cache.
 *
 * <p>Cache operations are best effort: a Redis outage is logged and treated as a
 * miss so redirects continue to be served from PostgreSQL. This is the
 * cache-aside pattern with graceful degradation.</p>
 */
public final class RedisCacheStore implements CacheStore {

    private static final Logger LOGGER = LoggerFactory.getLogger(RedisCacheStore.class);

    private final JedisPool pool;
    private final InstrumentationService instrumentation;

    public RedisCacheStore(AppConfig config) {
        this(config, InstrumentationService.noop());
    }

    public RedisCacheStore(AppConfig config, InstrumentationService instrumentation) {
        this.instrumentation = instrumentation;
        JedisPoolConfig poolConfig = new JedisPoolConfig();
        poolConfig.setMaxTotal(16);
        poolConfig.setMaxIdle(8);
        poolConfig.setMinIdle(1);
        poolConfig.setMaxWaitMillis(config.redisTimeoutMs());
        poolConfig.setTestOnBorrow(true);
        poolConfig.setTestWhileIdle(true);
        poolConfig.setMinEvictableIdleTimeMillis(60_000);
        poolConfig.setTimeBetweenEvictionRunsMillis(30_000);

        String password = config.redisPassword().isBlank() ? null : config.redisPassword();
        this.pool = new JedisPool(
                poolConfig,
                config.redisHost(),
                config.redisPort(),
                config.redisTimeoutMs(),
                password
        );

        if (ping()) {
            LOGGER.info("Connected to Redis at {}:{}", config.redisHost(), config.redisPort());
        } else {
            LOGGER.warn("Redis is not reachable at {}:{}; running in database-only mode",
                    config.redisHost(), config.redisPort());
        }
    }

    @Override
    public Optional<String> get(String key) {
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
