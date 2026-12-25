package com.urlshortener.db.migration.flyway;

import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
class MigrationTest {

    @Container
    private static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:16-alpine")
                    .withDatabaseName("urlshortener")
                    .withUsername("urlshortener")
                    .withPassword("urlshortener");

    @Test
    void appliesV1ToV4AgainstPostgresAndIsRepeatable() throws Exception {
        Migration.migrate(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
        Migration.migrate(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());

        try (Connection connection = DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
             Statement statement = connection.createStatement()) {
            assertThat(successfulVersions(statement)).containsExactly("1", "2", "3", "4");
            assertThat(scalar(statement,
                    "SELECT character_maximum_length FROM information_schema.columns "
                            + "WHERE table_name = 'urls' AND column_name = 'short_code'"))
                    .isEqualTo("64");
            assertThat(scalar(statement,
                    "SELECT character_maximum_length FROM information_schema.columns "
                            + "WHERE table_name = 'url_generation_idempotency' AND column_name = 'short_code'"))
                    .isEqualTo("64");
            assertThat(scalar(statement,
                    "SELECT COUNT(*) FROM pg_indexes WHERE indexname = 'idx_url_generation_idempotency_created_at'"))
                    .isEqualTo("1");
        }
    }

    private static List<String> successfulVersions(Statement statement) throws Exception {
        List<String> versions = new ArrayList<>();
        try (ResultSet rs = statement.executeQuery(
                "SELECT version FROM flyway_schema_history WHERE success ORDER BY installed_rank")) {
            while (rs.next()) {
                versions.add(rs.getString(1));
            }
        }
        return versions;
    }

    private static String scalar(Statement statement, String sql) throws Exception {
        try (ResultSet rs = statement.executeQuery(sql)) {
            rs.next();
            return rs.getString(1);
        }
    }
}
