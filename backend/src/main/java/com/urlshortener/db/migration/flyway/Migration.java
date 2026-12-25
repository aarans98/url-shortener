package com.urlshortener.db.migration.flyway;

import com.urlshortener.AppConfig;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Migration {

    private static final Logger LOGGER = LoggerFactory.getLogger(Migration.class);

    private Migration() {
    }

    public static void main(String[] args) {
        AppConfig config = AppConfig.fromEnvironment();
        migrate(config.databaseUrl(), config.databaseUser(), config.databasePassword());
    }

    public static void migrate(String jdbcUrl, String username, String password) {
        Flyway flyway = Flyway.configure()
                .dataSource(jdbcUrl, username, password)
                .locations("classpath:db/migration")
                .cleanDisabled(true)
                .load();
        MigrateResult result = flyway.migrate();
        LOGGER.info("Flyway applied {} migration(s); schema version {}",
                result.migrationsExecuted, result.targetSchemaVersion);
    }
}
