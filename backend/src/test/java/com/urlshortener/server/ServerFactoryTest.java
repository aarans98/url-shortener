package com.urlshortener.server;

import com.urlshortener.config.AppConfig;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ServerFactoryTest {

    @Test
    void closesResourcesWhenMigrationsFail() {
        // H2 runs without the PostgreSQL-specific migration syntax, so Flyway
        // fails after the pool and the metrics registry have been created.
        AppConfig config = new AppConfig(
                8080,
                "jdbc:h2:mem:factory-migration-failure;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
                "sa",
                "",
                2,
                "localhost",
                6379,
                "",
                200,
                "admin",
                "secret",
                "http://localhost:8080",
                30,
                "http://localhost:3000",
                false,
                60,
                1_000,
                6,
                5
        );

        assertThatThrownBy(() -> ServerFactory.create(config))
                .isInstanceOf(RuntimeException.class);
    }
}
