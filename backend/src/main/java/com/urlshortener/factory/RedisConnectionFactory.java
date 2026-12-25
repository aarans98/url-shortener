package com.urlshortener.factory;

import com.urlshortener.AppConfig;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.JedisPoolConfig;

public final class RedisConnectionFactory {

    private RedisConnectionFactory() {
    }

    public static JedisPool create(AppConfig config) {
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
        return new JedisPool(
                poolConfig,
                config.redisHost(),
                config.redisPort(),
                config.redisTimeoutMs(),
                password
        );
    }
}
