package com.urlshortener.analytics.worker.instrumentation;

import com.urlshortener.analytics.worker.deadletter.DeadLetter;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;

public final class InstrumentationService {

    private final MeterRegistry registry;
    private final Counter inserted;
    private final Counter conflicts;
    private final Counter deriveFailures;
    private final AtomicLong deriveLastSuccessEpochSeconds = new AtomicLong();

    public InstrumentationService(MeterRegistry registry) {
        this.registry = registry;
        this.inserted = registry.counter("analytics.worker.inserted");
        this.conflicts = registry.counter("analytics.worker.conflicts");
        this.deriveFailures = registry.counter("analytics.derive.failures");
        registry.gauge("analytics.derive.last_success_timestamp", deriveLastSuccessEpochSeconds);
    }

    public void deriveFailed() {
        deriveFailures.increment();
    }

    public void deriveSucceeded(Instant completedAt) {
        deriveLastSuccessEpochSeconds.set(completedAt.getEpochSecond());
    }

    public void inserted(int count) {
        inserted.increment(count);
    }

    public void conflicts(int count) {
        conflicts.increment(count);
    }

    public void deadLettered(DeadLetter.Reason reason, int count) {
        registry.counter("analytics.dlq", "reason", reason.label()).increment(count);
    }
}
