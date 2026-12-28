package com.urlshortener.factory;

import com.urlshortener.AppConfig;
import com.urlshortener.Server;
import com.urlshortener.analytics.AnalyticsPublisher;
import com.urlshortener.analytics.AnalyticsReadApi;
import com.urlshortener.analytics.AnalyticsReadSettings;
import com.urlshortener.controller.HealthController;
import com.urlshortener.controller.UrlController;
import com.urlshortener.interceptors.AuthFilter;
import com.urlshortener.interceptors.RateLimitFilter;
import com.urlshortener.instrumentation.InstrumentationService;
import com.urlshortener.instrumentation.MetricsRegistryFactory;
import com.urlshortener.repository.RedisCacheRepository;
import com.urlshortener.repository.UrlRepository;
import com.urlshortener.repository.cache.CacheStore;
import com.urlshortener.service.Base62ShortCodeGenerator;
import com.urlshortener.service.ExpiredUrlCleanupJob;
import com.urlshortener.service.UrlService;
import com.urlshortener.validators.UrlValidator;
import com.zaxxer.hikari.HikariDataSource;
import org.jdbi.v3.core.Jdbi;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import redis.clients.jedis.JedisPool;

import java.time.Clock;

public final class ServerFactory {

    private static final Logger LOGGER = LoggerFactory.getLogger(ServerFactory.class);

    private ServerFactory() {
    }

    public static Server create(AppConfig config) {
        return create(config, AnalyticsReadSettings.fromMap(System.getenv()));
    }

    public static Server create(AppConfig config, AnalyticsReadSettings analyticsReadSettings) {
        MetricsRegistryFactory.MetricsRuntime metricsRuntime = MetricsRegistryFactory.create();
        HikariDataSource dataSource = DBFactory.createDataSource(config, metricsRuntime);
        try {
            return create(config, metricsRuntime, dataSource, RedisConnectionFactory.create(config), analyticsReadSettings);
        } catch (RuntimeException exception) {
            dataSource.close();
            metricsRuntime.close();
            throw exception;
        }
    }

    @SuppressWarnings("PMD.CloseResource")
    public static Server create(AppConfig config,
                                MetricsRegistryFactory.MetricsRuntime metricsRuntime,
                                HikariDataSource dataSource,
                                JedisPool jedisPool,
                                AnalyticsReadSettings analyticsReadSettings) {
        InstrumentationService instrumentation = new InstrumentationService(metricsRuntime.registry());
        AnalyticsReadApi analyticsRead = AnalyticsReadFactory.create(analyticsReadSettings, instrumentation, metricsRuntime);
        Jdbi jdbi = DBFactory.createJdbi(dataSource);

        RedisCacheRepository redis = new RedisCacheRepository(jedisPool, instrumentation);
        logRedisReachability(config, redis);
        try {
            CacheStore cache = redis;
            UrlRepository persistence = new UrlRepository(jdbi, instrumentation);

            UrlService urlService = new UrlService(
                    persistence,
                    cache,
                    new Base62ShortCodeGenerator(config.shortCodeLength()),
                    new UrlValidator(),
                    config,
                    Clock.systemUTC()
            );

            AnalyticsPublisher analytics = AnalyticsFactory.create(config, instrumentation, Clock.systemUTC());
            UrlController urlController = new UrlController(urlService, config, analytics);
            HealthController healthController = new HealthController(persistence, cache);
            AuthFilter authFilter = new AuthFilter(config, instrumentation);
            RateLimitFilter rateLimitFilter = new RateLimitFilter(config, instrumentation);
            ExpiredUrlCleanupJob cleanupJob = new ExpiredUrlCleanupJob(persistence, config, instrumentation);

            return new Server(
                    config,
                    urlController,
                    healthController,
                    authFilter,
                    rateLimitFilter,
                    cache,
                    dataSource,
                    cleanupJob,
                    instrumentation,
                    metricsRuntime,
                    analytics,
                    analyticsRead
            );
        } catch (RuntimeException exception) {
            try {
                redis.close();
            } catch (RuntimeException closeException) {
                exception.addSuppressed(closeException);
            }
            analyticsRead.close();
            throw exception;
        }
    }

    private static void logRedisReachability(AppConfig config, RedisCacheRepository redis) {
        if (redis.ping()) {
            LOGGER.info("Connected to Redis at {}:{}", config.redisHost(), config.redisPort());
        } else {
            LOGGER.warn("Redis is not reachable at {}:{}; running in database-only mode",
                    config.redisHost(), config.redisPort());
        }
    }
}
