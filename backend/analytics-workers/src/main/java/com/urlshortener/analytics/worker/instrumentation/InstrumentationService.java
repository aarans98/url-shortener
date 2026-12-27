package com.urlshortener.analytics.worker.instrumentation;

import com.urlshortener.analytics.worker.deadletter.DeadLetter;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

public final class InstrumentationService {

    private final MeterRegistry registry;
    private final Counter inserted;
    private final Counter conflicts;

    public InstrumentationService(MeterRegistry registry) {
        this.registry = registry;
        this.inserted = registry.counter("analytics.worker.inserted");
        this.conflicts = registry.counter("analytics.worker.conflicts");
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
