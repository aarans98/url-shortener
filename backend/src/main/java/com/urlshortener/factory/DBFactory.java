package com.urlshortener.factory;

import com.urlshortener.AppConfig;
import com.urlshortener.instrumentation.MetricsRegistryFactory;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.metrics.micrometer.MicrometerMetricsTrackerFactory;
import org.jdbi.v3.core.Jdbi;
import org.jdbi.v3.sqlobject.SqlObjectPlugin;

import javax.sql.DataSource;

public final class DBFactory {

    private DBFactory() {
    }

    public static HikariDataSource createDataSource(AppConfig config, MetricsRegistryFactory.MetricsRuntime metricsRuntime) {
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
        hikariConfig.setMetricsTrackerFactory(
                new MicrometerMetricsTrackerFactory(metricsRuntime.registry())
        );
        return new HikariDataSource(hikariConfig);
    }

    public static Jdbi createJdbi(DataSource dataSource) {
        return Jdbi.create(dataSource).installPlugin(new SqlObjectPlugin());
    }
}
