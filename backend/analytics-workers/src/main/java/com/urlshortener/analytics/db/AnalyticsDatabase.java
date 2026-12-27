package com.urlshortener.analytics.db;

import org.flywaydb.core.Flyway;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;

public final class AnalyticsDatabase {

    private static final String MIGRATION_LOCATION = "classpath:db/analytics";
    private static final String REMOVE_RETENTION_SQL =
            "SELECT remove_retention_policy('analytics_events', if_exists => TRUE)";
    private static final String ADD_RETENTION_SQL =
            "SELECT add_retention_policy('analytics_events', make_interval(days => ?))";

    private final AnalyticsDbConfig config;

    public AnalyticsDatabase(AnalyticsDbConfig config) {
        this.config = config;
    }

    public void bootstrap() {
        migrate();
        applyRawRetention();
    }

    public int migrate() {
        return Flyway.configure()
                .dataSource(config.url(), null, null)
                .locations(MIGRATION_LOCATION)
                .cleanDisabled(true)
                .load()
                .migrate()
                .migrationsExecuted;
    }

    public void applyRawRetention() {
        try (Connection connection = DriverManager.getConnection(config.url())) {
            replaceRetentionPolicy(connection);
        } catch (SQLException exception) {
            throw new IllegalStateException("Failed to apply analytics raw retention policy", exception);
        }
    }

    private void replaceRetentionPolicy(Connection connection) throws SQLException {
        try (PreparedStatement remove = connection.prepareStatement(REMOVE_RETENTION_SQL)) {
            remove.execute();
        }
        try (PreparedStatement add = connection.prepareStatement(ADD_RETENTION_SQL)) {
            add.setInt(1, config.rawRetentionDays());
            add.execute();
        }
    }
}
