package com.urlshortener.analytics.worker.derive;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class DeriveSchedulerTest {

    private static final LocalTime RUN_AT = LocalTime.of(0, 30);

    @Test
    void delayIsTimeUntilTodaysRunWhenItIsStillAhead() {
        Instant now = Instant.parse("2026-12-28T00:00:00Z");

        assertThat(DeriveScheduler.delayUntilNext(now, RUN_AT)).isEqualTo(Duration.ofMinutes(30));
    }

    @Test
    void delayWrapsToTomorrowWhenTodaysRunTimeHasPassed() {
        Instant now = Instant.parse("2026-12-28T00:31:00Z");

        assertThat(DeriveScheduler.delayUntilNext(now, RUN_AT)).isEqualTo(Duration.ofHours(23).plusMinutes(59));
    }

    @Test
    void delayIsAFullDayWhenExactlyAtRunTime() {
        Instant now = Instant.parse("2026-12-28T00:30:00Z");

        assertThat(DeriveScheduler.delayUntilNext(now, RUN_AT)).isEqualTo(Duration.ofDays(1));
    }

    @Test
    void runsJobAndReschedulesUntilClosed() throws InterruptedException {
        Clock justBeforeRun = Clock.fixed(Instant.parse("2026-12-28T00:29:59.950Z"), ZoneOffset.UTC);
        CountDownLatch runs = new CountDownLatch(2);
        ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor();
        DeriveScheduler scheduler = new DeriveScheduler(runs::countDown, RUN_AT, justBeforeRun, executor);

        scheduler.start();

        assertThat(runs.await(5, TimeUnit.SECONDS)).isTrue();
        scheduler.close();
        assertThat(executor.isShutdown()).isTrue();
    }
}
