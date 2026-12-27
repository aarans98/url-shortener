package com.urlshortener.analytics.db;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.jdbi.v3.core.Jdbi;
import org.jdbi.v3.sqlobject.SqlObjectPlugin;

import javax.sql.DataSource;

public final class AnalyticsDataSourceFactory {

    private static final int MAXIMUM_POOL_SIZE = 4;

    private AnalyticsDataSourceFactory() {
    }

    public static Jdbi createJdbi(DataSource dataSource) {
        Jdbi jdbi = Jdbi.create(dataSource);
        jdbi.installPlugin(new SqlObjectPlugin());
        return jdbi;
    }

    public static HikariDataSource create(AnalyticsDbConfig config) {
        HikariConfig hikariConfig = new HikariConfig();
        hikariConfig.setJdbcUrl(config.url());
        hikariConfig.setMaximumPoolSize(MAXIMUM_POOL_SIZE);
        hikariConfig.setMinimumIdle(1);
        hikariConfig.setPoolName("analytics-worker-db");
        hikariConfig.setConnectionTimeout(5_000);
        hikariConfig.setValidationTimeout(2_000);
        hikariConfig.setMaxLifetime(1_800_000);
        return new HikariDataSource(hikariConfig);
    }
}
