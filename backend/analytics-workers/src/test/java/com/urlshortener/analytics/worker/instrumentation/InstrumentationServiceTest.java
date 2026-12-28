package com.urlshortener.analytics.worker.instrumentation;

import com.urlshortener.analytics.worker.deadletter.DeadLetter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class InstrumentationServiceTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final InstrumentationService instrumentation = new InstrumentationService(registry);

    @Test
    void countsInsertedAndConflicts() {
        instrumentation.inserted(4);
        instrumentation.conflicts(2);

        assertThat(registry.counter("analytics.worker.inserted").count()).isEqualTo(4.0);
        assertThat(registry.counter("analytics.worker.conflicts").count()).isEqualTo(2.0);
    }

    @Test
    void deadLettersAreTaggedByReason() {
        instrumentation.deadLettered(DeadLetter.Reason.INVALID_EVENT, 3);
        instrumentation.deadLettered(DeadLetter.Reason.DB_UNAVAILABLE, 5);

        assertThat(registry.counter("analytics.dlq", "reason", "invalid_event").count()).isEqualTo(3.0);
        assertThat(registry.counter("analytics.dlq", "reason", "db_unavailable").count()).isEqualTo(5.0);
    }

    @Test
    void deriveFailuresAreCounted() {
        instrumentation.deriveFailed();
        instrumentation.deriveFailed();

        assertThat(registry.counter("analytics.derive.failures").count()).isEqualTo(2.0);
    }

    @Test
    void deriveLastSuccessGaugeHoldsEpochSecondsOfLatestSuccess() {
        instrumentation.deriveSucceeded(Instant.parse("2026-12-28T00:31:00Z"));

        assertThat(registry.get("analytics.derive.last_success_timestamp").gauge().value())
                .isEqualTo(Instant.parse("2026-12-28T00:31:00Z").getEpochSecond());
    }

    @Test
    void rawStoreSampleSetsRawStoreGauges() {
        instrumentation.rawStoreSampled(12, 4096, 1, 90);

        assertThat(registry.get("analytics.raw.chunks").gauge().value()).isEqualTo(12.0);
        assertThat(registry.get("analytics.raw.bytes").gauge().value()).isEqualTo(4096.0);
        assertThat(registry.get("analytics.retention.failures").gauge().value()).isEqualTo(1.0);
        assertThat(registry.get("analytics.raw.retention_days").gauge().value()).isEqualTo(90.0);
    }
}
