package com.urlshortener.analytics.worker.integration;

import com.urlshortener.analytics.db.AnalyticsDatabase;
import com.urlshortener.analytics.db.AnalyticsDbConfig;
import com.urlshortener.analytics.worker.BatchProcessor;
import com.urlshortener.analytics.worker.SourceRecord;
import com.urlshortener.analytics.worker.deadletter.DeadLetter;
import com.urlshortener.analytics.worker.deadletter.RecordingDeadLetters;
import com.urlshortener.analytics.worker.instrumentation.InstrumentationService;
import com.urlshortener.analytics.worker.repository.EventRepository;
import com.urlshortener.analytics.worker.repository.JdbiEventRepository;
import com.urlshortener.analytics.worker.repository.WriteResult;
import com.urlshortener.analytics.worker.testdata.EventJson;
import com.urlshortener.analytics.worker.testdata.TimescaleDatabase;
import com.urlshortener.events.model.LinkEvent;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
class DbOutageIntegrationTest {

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = TimescaleDatabase.newContainer();

    @Test
    void outageRetriesWithBackoffThenDeadLettersEveryValidRecord() {
        AnalyticsDbConfig config = new AnalyticsDbConfig(TimescaleDatabase.jdbcUrl(POSTGRES), 90);
        new AnalyticsDatabase(config).migrate();
        RecordingDeadLetters deadLetters = new RecordingDeadLetters();
        SimpleMeterRegistry registry = new SimpleMeterRegistry();

        try (HikariDataSource dataSource = shortTimeoutDataSource(config)) {
            CountingRepository repository = new CountingRepository(new JdbiEventRepository(dataSource));
            BatchProcessor processor = new BatchProcessor(repository, deadLetters,
                    new InstrumentationService(registry), 2, 100);

            POSTGRES.stop();
            long startedAt = System.nanoTime();
            processor.process(List.of(
                    new SourceRecord("a", EventJson.redirected(EventJson.newEventId(), "aB3xY")),
                    new SourceRecord("b", EventJson.notFound(EventJson.newEventId(), "zZ9yY"))));
            Duration elapsed = Duration.ofNanos(System.nanoTime() - startedAt);

            assertThat(repository.calls()).isEqualTo(3);
            assertThat(elapsed).isGreaterThanOrEqualTo(Duration.ofMillis(300));
        }

        assertThat(deadLetters.letters()).hasSize(2)
                .allSatisfy(letter -> {
                    assertThat(letter.reason()).isEqualTo(DeadLetter.Reason.DB_UNAVAILABLE);
                    assertThat(letter.detail()).isEqualTo("analytics batch write failed");
                });
        assertThat(deadLetters.letters()).extracting(letter -> letter.source().key()).containsExactly("a", "b");
        assertThat(registry.counter("analytics.dlq", "reason", "db_unavailable").count()).isEqualTo(2.0);
        assertThat(registry.counter("analytics.worker.inserted").count()).isZero();
    }

    private static HikariDataSource shortTimeoutDataSource(AnalyticsDbConfig config) {
        HikariConfig hikariConfig = new HikariConfig();
        hikariConfig.setJdbcUrl(config.url());
        hikariConfig.setMaximumPoolSize(1);
        hikariConfig.setMinimumIdle(0); // a stale idle connection fails mid-batch, which pgjdbc asserts on under -ea
        hikariConfig.setPoolName("analytics-outage-test");
        hikariConfig.setConnectionTimeout(1_000);
        hikariConfig.setValidationTimeout(500);
        return new HikariDataSource(hikariConfig);
    }

    private static final class CountingRepository implements EventRepository {

        private final EventRepository delegate;
        private int calls;

        CountingRepository(EventRepository delegate) {
            this.delegate = delegate;
        }

        @Override
        public WriteResult insertBatch(List<LinkEvent> events) {
            calls++;
            return delegate.insertBatch(events);
        }

        int calls() {
            return calls;
        }
    }
}
