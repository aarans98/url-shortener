package com.urlshortener.server;

import com.urlshortener.Server;
import com.urlshortener.config.AppConfig;
import com.urlshortener.controller.HealthController;
import com.urlshortener.controller.UrlController;
import com.urlshortener.filter.AuthFilter;
import com.urlshortener.repository.UrlPersistence;
import com.urlshortener.repository.cache.CacheStore;
import com.urlshortener.repository.cache.RedisCacheStore;
import com.urlshortener.service.Base62ShortCodeGenerator;
import com.urlshortener.service.ExpiredUrlCleanupJob;
import com.urlshortener.service.UrlService;
import com.urlshortener.validator.UrlValidator;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.jdbi.v3.core.Jdbi;
import org.jdbi.v3.sqlobject.SqlObjectPlugin;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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

    public static Server create(AppConfig config) {
        HikariDataSource dataSource = createDataSource(config);
        try {
            migrate(dataSource);

            Jdbi jdbi = Jdbi.create(dataSource)
                    .installPlugin(new SqlObjectPlugin());

            CacheStore cache = new RedisCacheStore(config);
            UrlPersistence persistence = new UrlPersistence(jdbi);

            UrlService urlService = new UrlService(
                    persistence,
                    cache,
                    new Base62ShortCodeGenerator(config.shortCodeLength()),
                    new UrlValidator(),
                    config,
                    Clock.systemUTC()
            );

            UrlController urlController = new UrlController(urlService);
            HealthController healthController = new HealthController(persistence, cache);
            AuthFilter authFilter = new AuthFilter(config);
            ExpiredUrlCleanupJob cleanupJob = new ExpiredUrlCleanupJob(persistence, config);

            return new Server(
                    config,
                    urlController,
                    healthController,
                    authFilter,
                    cache,
                    dataSource,
                    cleanupJob
            );
        } catch (RuntimeException exception) {
            dataSource.close();
            throw exception;
        }
    }

    private static HikariDataSource createDataSource(AppConfig config) {
        HikariConfig hikariConfig = new HikariConfig();
        hikariConfig.setJdbcUrl(config.databaseUrl());
        hikariConfig.setUsername(config.databaseUser());
        hikariConfig.setPassword(config.databasePassword());
        hikariConfig.setMaximumPoolSize(config.databasePoolSize());
        hikariConfig.setMinimumIdle(1);
        hikariConfig.setPoolName("url-shortener-db");
        hikariConfig.setConnectionTimeout(5_000);
        hikariConfig.setValidationTimeout(2_000);
        hikariConfig.setMaxLifetime(1_800_000);
        return new HikariDataSource(hikariConfig);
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
