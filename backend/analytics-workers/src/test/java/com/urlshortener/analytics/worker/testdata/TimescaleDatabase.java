package com.urlshortener.analytics.worker.testdata;

import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.containers.wait.strategy.WaitAllStrategy;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;

public final class TimescaleDatabase {

    private static final DockerImageName IMAGE =
            DockerImageName.parse("timescale/timescaledb:2.17.2-pg16").asCompatibleSubstituteFor("postgres");

    private TimescaleDatabase() {
    }

    public static PostgreSQLContainer<?> newContainer() {
        return new PostgreSQLContainer<>(IMAGE)
                .waitingFor(new WaitAllStrategy()
                        .withStrategy(Wait.forSuccessfulCommand("pg_isready -h 127.0.0.1"))
                        .withStrategy(Wait.forListeningPort())
                        .withStartupTimeout(Duration.ofSeconds(120)));
    }

    public static String jdbcUrl(PostgreSQLContainer<?> container) {
        return "jdbc:postgresql://%s:%d/%s?user=%s&password=%s".formatted(
                container.getHost(), container.getMappedPort(5432), container.getDatabaseName(),
                container.getUsername(), container.getPassword());
    }
}
