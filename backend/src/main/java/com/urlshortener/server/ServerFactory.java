package com.urlshortener.server;

import com.urlshortener.Server;
import com.urlshortener.config.AppConfig;
import com.urlshortener.controller.HealthController;
import com.urlshortener.controller.UrlController;
import com.urlshortener.filter.AuthFilter;
import com.urlshortener.metrics.InstrumentationService;
import com.urlshortener.metrics.MetricsRegistryFactory;
import com.urlshortener.factory.DataSourceFactory;
import com.urlshortener.repository.UrlPersistence;
import com.urlshortener.repository.cache.CacheStore;
import com.urlshortener.repository.cache.InstrumentedCacheStore;
import com.urlshortener.repository.cache.RedisCacheStore;
import com.urlshortener.factory.RedisPoolFactory;
import com.urlshortener.service.Base62ShortCodeGenerator;
import com.urlshortener.service.ExpiredUrlCleanupJob;
import com.urlshortener.service.UrlService;
import com.urlshortener.validator.UrlValidator;
import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.jdbi.v3.core.Jdbi;
import org.jdbi.v3.sqlobject.SqlObjectPlugin;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import redis.clients.jedis.JedisPool;

import javax.sql.DataSource;
import java.time.Clock;

/**
 * Composition root. Builds the database pool, runs migrations, wires
 * repositories/services/controllers and returns a ready-to-start {@link Server}.
 */
public final class ServerFactory {

    private static final Logger LOGGER = LoggerFactory.getLogger(ServerFactory.class);

    private ServerFactory() {
    }

    @SuppressWarnings("PMD.CloseResource") // redis is closed on creation failure; Server owns it on success
    public static Server create(AppConfig config) {
        MetricsRegistryFactory.MetricsRuntime metricsRuntime = MetricsRegistryFactory.create();
        InstrumentationService instrumentation = new InstrumentationService(metricsRuntime.registry());
        HikariDataSource dataSource = DataSourceFactory.create(config, metricsRuntime);
        try {
            migrate(dataSource);

            Jdbi jdbi = Jdbi.create(dataSource)
                    .installPlugin(new SqlObjectPlugin());

            JedisPool jedisPool = RedisPoolFactory.create(config);
            RedisCacheStore redis = new RedisCacheStore(jedisPool, instrumentation);
            logRedisReachability(config, redis);
            try {
                CacheStore cache = new InstrumentedCacheStore(redis, instrumentation);
                UrlPersistence persistence = new UrlPersistence(jdbi, instrumentation);

                UrlService urlService = new UrlService(
                        persistence,
                        cache,
                        new Base62ShortCodeGenerator(config.shortCodeLength()),
                        new UrlValidator(),
                        config,
                        Clock.systemUTC()
                );

                UrlController urlController = new UrlController(urlService, config);
                HealthController healthController = new HealthController(persistence, cache);
                AuthFilter authFilter = new AuthFilter(config, instrumentation);
                com.urlshortener.filter.RateLimitFilter rateLimitFilter = new com.urlshortener.filter.RateLimitFilter(config, instrumentation);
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
                        metricsRuntime
                );
            } catch (RuntimeException exception) {
                try {
                    redis.close();
                } catch (RuntimeException closeException) {
                    exception.addSuppressed(closeException);
                }
                throw exception;
            }
        } catch (RuntimeException exception) {
            dataSource.close();
            metricsRuntime.close();
            throw exception;
        }
    }

    private static void logRedisReachability(AppConfig config, RedisCacheStore redis) {
        if (redis.ping()) {
            LOGGER.info("Connected to Redis at {}:{}", config.redisHost(), config.redisPort());
        } else {
            LOGGER.warn("Redis is not reachable at {}:{}; running in database-only mode",
                    config.redisHost(), config.redisPort());
        }
    }

    private static void migrate(DataSource dataSource) {
        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .cleanDisabled(true)
                .load();
        MigrateResult result = flyway.migrate();
        LOGGER.info("Flyway applied {} migration(s); schema version {}",
                result.migrationsExecuted, result.targetSchemaVersion);
    }
}
