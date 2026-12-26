package com.urlshortener.db.migration.flyway;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MigrationTest {

    private static final String JDBC_URL = "jdbc:postgresql://localhost:5432/urlshortener";

    @Test
    void configuresFlywayAgainstClasspathMigrationsWithCleanDisabledAndMigrates() {
        FluentConfiguration configuration = mock(FluentConfiguration.class);
        Flyway flyway = mock(Flyway.class);
        MigrateResult result = mock(MigrateResult.class);
        when(configuration.dataSource(anyString(), anyString(), anyString())).thenReturn(configuration);
        when(configuration.locations(anyString())).thenReturn(configuration);
        when(configuration.cleanDisabled(true)).thenReturn(configuration);
        when(configuration.load()).thenReturn(flyway);
        when(flyway.migrate()).thenReturn(result);

        try (MockedStatic<Flyway> flywayStatic = mockStatic(Flyway.class)) {
            flywayStatic.when(Flyway::configure).thenReturn(configuration);

            Migration.migrate(JDBC_URL, "migrator", "placeholder");
        }

        verify(configuration).dataSource(JDBC_URL, "migrator", "placeholder");
        verify(configuration).locations("classpath:db/migration");
        verify(configuration).cleanDisabled(true);
        verify(flyway).migrate();
    }

    @Test
    void propagatesMigrationFailuresToTheCaller() {
        FluentConfiguration configuration = mock(FluentConfiguration.class);
        Flyway flyway = mock(Flyway.class);
        when(configuration.dataSource(eq(JDBC_URL), anyString(), anyString())).thenReturn(configuration);
        when(configuration.locations(anyString())).thenReturn(configuration);
        when(configuration.cleanDisabled(true)).thenReturn(configuration);
        when(configuration.load()).thenReturn(flyway);
        when(flyway.migrate()).thenThrow(new IllegalStateException("boom"));

        try (MockedStatic<Flyway> flywayStatic = mockStatic(Flyway.class)) {
            flywayStatic.when(Flyway::configure).thenReturn(configuration);

            assertThatThrownBy(
                    () -> Migration.migrate(JDBC_URL, "migrator", "placeholder"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("boom");
        }
    }
}
