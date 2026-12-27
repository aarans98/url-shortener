package com.urlshortener.analytics.worker.derive;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public final class DeriveScheduler implements AutoCloseable {

    private final Runnable job;
    private final LocalTime runAtUtc;
    private final Clock clock;
    private final ScheduledExecutorService executor;

    public DeriveScheduler(Runnable job, LocalTime runAtUtc, Clock clock, ScheduledExecutorService executor) {
        this.job = job;
        this.runAtUtc = runAtUtc;
        this.clock = clock;
        this.executor = executor;
    }

    public void start() {
        scheduleNext();
    }

    static Duration delayUntilNext(Instant now, LocalTime runAtUtc) {
        ZonedDateTime current = ZonedDateTime.ofInstant(now, ZoneOffset.UTC);
        ZonedDateTime next = current.toLocalDate().atTime(runAtUtc).atZone(ZoneOffset.UTC);
        if (!next.isAfter(current)) {
            next = next.plusDays(1);
        }
        return Duration.between(current, next);
    }

    @Override
    public void close() {
        executor.shutdownNow();
    }

    private void scheduleNext() {
        Duration delay = delayUntilNext(clock.instant(), runAtUtc);
        executor.schedule(this::runAndReschedule, delay.toMillis(), TimeUnit.MILLISECONDS);
    }

    private void runAndReschedule() {
        job.run();
        scheduleNext();
    }
}
