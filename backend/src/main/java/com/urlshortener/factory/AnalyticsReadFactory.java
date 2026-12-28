package com.urlshortener.factory;

import com.urlshortener.analytics.AnalyticsReadApi;
import com.urlshortener.analytics.AnalyticsReadSettings;
import com.urlshortener.controller.AnalyticsController;
import com.urlshortener.instrumentation.InstrumentationService;
import com.urlshortener.instrumentation.MetricsRegistryFactory;
import com.urlshortener.interceptors.AuthFilter;
import com.urlshortener.repository.AnalyticsRepository;
import com.urlshortener.service.AnalyticsService;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.metrics.micrometer.MicrometerMetricsTrackerFactory;
import org.jdbi.v3.core.Jdbi;

import javax.sql.DataSource;

public final class AnalyticsReadFactory {

    private static final String POOL_NAME = "analytics-read-db";
    private static final int MAXIMUM_POOL_SIZE = 4;

    private AnalyticsReadFactory() {
    }

    public static AnalyticsReadApi create(AnalyticsReadSettings settings,
                                          InstrumentationService instrumentation,
                                          MetricsRegistryFactory.MetricsRuntime metricsRuntime) {
        HikariDataSource dataSource = createDataSource(settings.dbUrl(), metricsRuntime);
        try {
            return new AnalyticsReadApi(
                    controller(dataSource, instrumentation),
                    new AuthFilter(settings.adminUsername(), settings.adminPassword(), instrumentation),
                    dataSource);
        } catch (RuntimeException exception) {
            dataSource.close();
            throw exception;
        }
    }

    private static HikariDataSource createDataSource(String jdbcUrl, MetricsRegistryFactory.MetricsRuntime metricsRuntime) {
        HikariConfig hikariConfig = new HikariConfig();
        hikariConfig.setJdbcUrl(jdbcUrl);
        hikariConfig.setReadOnly(true);
        hikariConfig.setMaximumPoolSize(MAXIMUM_POOL_SIZE);
        hikariConfig.setMinimumIdle(1);
        hikariConfig.setPoolName(POOL_NAME);
        hikariConfig.setConnectionTimeout(5_000);
        hikariConfig.setValidationTimeout(2_000);
        hikariConfig.setMaxLifetime(1_800_000);
        // Negative value: an unreachable analytics DB must not block server startup.
        hikariConfig.setInitializationFailTimeout(-1);
        hikariConfig.setMetricsTrackerFactory(
                new MicrometerMetricsTrackerFactory(metricsRuntime.registry())
        );
        return new HikariDataSource(hikariConfig);
    }

    private static AnalyticsController controller(DataSource dataSource, InstrumentationService instrumentation) {
        Jdbi jdbi = DBFactory.createJdbi(dataSource);
        AnalyticsService service = new AnalyticsService(new AnalyticsRepository(jdbi, instrumentation));
        return new AnalyticsController(service);
    }
}
