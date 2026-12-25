package com.urlshortener.db.migration.flyway;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MigrationTest {

    @Test
    void failsWhenMigrationSqlIsNotSupportedByTheDatabase() {
        // H2 rejects the PostgreSQL-specific DDL in the V1..V4 scripts.
        assertThatThrownBy(() -> Migration.migrate(
                "jdbc:h2:mem:migration-failure;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
                "sa",
                ""))
                .isInstanceOf(RuntimeException.class);
    }
}
