package com.urlshortener.controller;

import com.urlshortener.api.dto.HealthResponse;
import com.urlshortener.repository.UrlPersistence;
import com.urlshortener.repository.cache.CacheStore;
import com.urlshortener.util.JsonUtils;
import org.jdbi.v3.core.Jdbi;
import org.jdbi.v3.sqlobject.SqlObjectPlugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import spark.Response;

import java.time.Duration;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class HealthControllerTest {

    private Jdbi jdbi;
    private UrlPersistence persistence;

    @BeforeEach
    void setUp() {
        jdbi = Jdbi.create(
                "jdbc:h2:mem:health;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
                "sa",
                ""
        ).installPlugin(new SqlObjectPlugin());

        jdbi.useHandle(handle -> {
            handle.execute("DROP TABLE IF EXISTS urls");
            handle.execute("""
                    CREATE TABLE urls (
                        id BIGSERIAL PRIMARY KEY,
                        short_code VARCHAR(64) NOT NULL UNIQUE,
                        actual_url VARCHAR(1024) NOT NULL,
                        created_at TIMESTAMP WITH TIME ZONE NOT NULL,
                        expires_at TIMESTAMP WITH TIME ZONE NOT NULL
                    )
                    """);
        });

        persistence = new UrlPersistence(jdbi);
    }

    @Test
    void reportsUpWhenBothDependenciesRespond() throws Exception {
        HealthController controller = new HealthController(persistence, new FixedCache(true));
        TestResponse response = new TestResponse();

        String body = String.valueOf(controller.check(null, response));

        HealthResponse health = JsonUtils.read(body, HealthResponse.class);
        assertThat(response.status).isEqualTo(200);
        assertThat(health.status()).isEqualTo("UP");
        assertThat(health.database()).isEqualTo("UP");
        assertThat(health.cache()).isEqualTo("UP");
    }

    @Test
    void reportsDegradedWhenTheCacheIsDown() throws Exception {
        HealthController controller = new HealthController(persistence, new FixedCache(false));
        TestResponse response = new TestResponse();

        HealthResponse health = JsonUtils.read(String.valueOf(controller.check(null, response)), HealthResponse.class);

        assertThat(response.status).isEqualTo(200);
        assertThat(health.status()).isEqualTo("DEGRADED");
        assertThat(health.database()).isEqualTo("UP");
        assertThat(health.cache()).isEqualTo("DOWN");
    }

    @Test
    void reportsDownWhenTheDatabaseIsDown() throws Exception {
        // Closing the pool makes every connection attempt fail, which is what
        // an actually unreachable database looks like to the health endpoint.
        com.zaxxer.hikari.HikariDataSource closedPool = new com.zaxxer.hikari.HikariDataSource();
        closedPool.setJdbcUrl("jdbc:h2:mem:health-down;DB_CLOSE_DELAY=-1");
        closedPool.setUsername("sa");
        closedPool.setPassword("");
        closedPool.setMaximumPoolSize(1);
        Jdbi downJdbi = Jdbi.create(closedPool).installPlugin(new SqlObjectPlugin());
        UrlPersistence downPersistence = new UrlPersistence(downJdbi);
        closedPool.close();

        HealthController controller = new HealthController(downPersistence, new FixedCache(true));
        TestResponse response = new TestResponse();

        HealthResponse health = JsonUtils.read(String.valueOf(controller.check(null, response)), HealthResponse.class);

        assertThat(response.status).isEqualTo(503);
        assertThat(health.status()).isEqualTo("DOWN");
        assertThat(health.database()).isEqualTo("DOWN");
        assertThat(health.cache()).isEqualTo("UP");
    }

    private static final class FixedCache implements CacheStore {

        private final boolean healthy;

        private FixedCache(boolean healthy) {
            this.healthy = healthy;
        }

        @Override
        public Optional<String> get(String key) {
            return Optional.empty();
        }

        @Override
        public void put(String key, String value, Duration ttl) {
        }

        @Override
        public void delete(String key) {
        }

        @Override
        public boolean ping() {
            return healthy;
        }

        @Override
        public void close() {
        }
    }

    private static final class TestResponse extends Response {

        private int status;
        private String type;

        @Override
        public void status(int status) {
            this.status = status;
        }

        @Override
        public int status() {
            return status;
        }

        @Override
        public void type(String contentType) {
            this.type = contentType;
        }

        @Override
        public String type() {
            return type;
        }
    }
}
