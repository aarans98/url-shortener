package com.urlshortener.analytics;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.urlshortener.events.util.VisitorHasher;
import com.urlshortener.instrumentation.InstrumentationService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KafkaAnalyticsPublisherTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-27T10:00:00Z"), ZoneOffset.UTC);
    private static final String TOPIC = "url-events";
    private static final String SECRET = "test-visitor-secret";
    private static final String UUID_V7 = "[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}";

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final InstrumentationService instrumentation = new InstrumentationService(registry);
    private final Producer<String, String> producer = mock(Producer.class);
    private KafkaAnalyticsPublisher publisher;

    @AfterEach
    void tearDown() {
        if (publisher != null) {
            publisher.close();
        }
    }

    @Test
    void queueFullDropsNewestEventWithoutBlocking() throws InterruptedException {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(producer.send(any())).thenAnswer(invocation -> {
            entered.countDown();
            release.await();
            return CompletableFuture.completedFuture(null);
        });
        publisher = newPublisher(1);
        try {
            publisher.linkNotFound("first");
            assertThat(entered.await(2, TimeUnit.SECONDS)).isTrue();
            publisher.linkNotFound("second");
            publisher.linkNotFound("warm-up");
            long started = System.nanoTime();
            publisher.linkNotFound("timed");
            long elapsedNanos = System.nanoTime() - started;

            assertThat(elapsedNanos).isLessThan(1_000_000L);
            assertThat(dropped("queue_full")).isEqualTo(2);
        } finally {
            release.countDown();
        }
    }

    @Test
    void retriedSendsReuseEventIdAsKey() {
        when(producer.send(any()))
                .thenReturn(CompletableFuture.failedFuture(new TimeoutException("broker slow")))
                .thenReturn(CompletableFuture.failedFuture(new TimeoutException("broker slow")))
                .thenReturn(CompletableFuture.completedFuture(null));
        publisher = newPublisher(10);

        publisher.linkNotFound("missing");

        ArgumentCaptor<ProducerRecord<String, String>> records = recordCaptor();
        verify(producer, timeout(2_000).times(3)).send(records.capture());
        List<ProducerRecord<String, String>> sent = records.getAllValues();
        String eventId = sent.get(0).key();
        assertThat(eventId).matches(UUID_V7);
        assertThat(sent).allSatisfy(record -> {
            assertThat(record.topic()).isEqualTo(TOPIC);
            assertThat(record.key()).isEqualTo(eventId);
            assertThat(record.value()).contains("\"event_id\":\"" + eventId + "\"");
        });
        assertThat(publishErrors()).isEqualTo(2);
    }

    @Test
    void persistentSendFailureDropsAfterMaxAttempts() {
        when(producer.send(any())).thenReturn(CompletableFuture.failedFuture(new TimeoutException("broker down")));
        publisher = newPublisher(10);

        publisher.linkNotFound("missing");
        publisher.close();

        verify(producer, times(3)).send(any());
        assertThat(publishErrors()).isEqualTo(3);
        assertThat(dropped("publish_failed")).isEqualTo(1);
        assertThat(dropped("shutdown")).isZero();
    }

    @Test
    void closeFlushesQueuedEventsBeforeReturning() {
        when(producer.send(any())).thenReturn(CompletableFuture.completedFuture(null));
        publisher = newPublisher(10);
        publisher.linkNotFound("a");
        publisher.linkNotFound("b");
        publisher.linkNotFound("c");

        publisher.close();

        verify(producer, times(3)).send(any());
        verify(producer).close(Duration.ZERO);
        assertThat(registry.get("analytics.publish.seconds").timer().count()).isEqualTo(3);
        assertThat(dropped("shutdown")).isZero();
    }

    @Test
    void closeCountsUnflushedEventsAsShutdown() {
        when(producer.send(any())).thenReturn(new CompletableFuture<>());
        publisher = newPublisher(10);
        publisher.linkNotFound("a");
        publisher.linkNotFound("b");
        publisher.linkNotFound("c");

        publisher.close();

        assertThat(dropped("shutdown")).isEqualTo(3);
        assertThat(offered()).isEqualTo(3);
    }

    @Test
    void offersAfterCloseCountAsShutdown() {
        publisher = newPublisher(10);
        publisher.close();

        publisher.linkNotFound("late");

        assertThat(dropped("shutdown")).isEqualTo(1);
        assertThat(offered()).isEqualTo(1);
    }

    @Test
    void sendCarriesOfferedRequestContextAndEventIdOnWorkerThread() {
        List<String> requestIds = new CopyOnWriteArrayList<>();
        List<String> eventIds = new CopyOnWriteArrayList<>();
        when(producer.send(any())).thenAnswer(invocation -> {
            requestIds.add(MDC.get("requestId"));
            eventIds.add(MDC.get("event_id"));
            return CompletableFuture.completedFuture(null);
        });
        publisher = newPublisher(10);
        try {
            MDC.put("requestId", "req-1");
            publisher.linkNotFound("first");
            MDC.clear();
            publisher.linkNotFound("second");
        } finally {
            MDC.clear();
        }

        publisher.close();

        ArgumentCaptor<ProducerRecord<String, String>> records = recordCaptor();
        verify(producer, times(2)).send(records.capture());
        assertThat(requestIds).containsExactly("req-1", null);
        assertThat(eventIds).containsExactly(
                records.getAllValues().get(0).key(),
                records.getAllValues().get(1).key());
    }

    @Test
    void publishedEventLogsTypeAndShortCodeAtDebugWithEventId() {
        when(producer.send(any())).thenReturn(CompletableFuture.completedFuture(null));
        Logger logger = (Logger) LoggerFactory.getLogger(KafkaAnalyticsPublisher.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.setLevel(Level.DEBUG);
        logger.addAppender(appender);
        try {
            publisher = newPublisher(10);
            publisher.linkNotFound("missing");
            publisher.close();

            ArgumentCaptor<ProducerRecord<String, String>> records = recordCaptor();
            verify(producer).send(records.capture());
            List<ILoggingEvent> published = appender.list.stream()
                    .filter(event -> event.getFormattedMessage().startsWith("analytics event published"))
                    .toList();
            assertThat(published).hasSize(1);
            assertThat(published.get(0).getLevel()).isEqualTo(Level.DEBUG);
            assertThat(published.get(0).getFormattedMessage())
                    .isEqualTo("analytics event published event_type=LINK_NOT_FOUND short_code=missing");
            assertThat(published.get(0).getMDCPropertyMap()).containsEntry("event_id", records.getValue().key());
        } finally {
            logger.detachAppender(appender);
            appender.stop();
            logger.setLevel(null);
        }
    }

    @Test
    void unbuildableEventCountsBuildFailureWithoutThrowing() {
        publisher = newPublisher(10);

        publisher.linkCreated("abc123", "owner", "not a url");

        assertThat(dropped("build_failed")).isEqualTo(1);
        assertThat(offered()).isEqualTo(1);
    }

    private KafkaAnalyticsPublisher newPublisher(int capacity) {
        return new KafkaAnalyticsPublisher(
                producer,
                TOPIC,
                capacity,
                CLOCK,
                new VisitorHasher(SECRET.getBytes(StandardCharsets.UTF_8)),
                instrumentation
        );
    }

    @SuppressWarnings("unchecked")
    private static ArgumentCaptor<ProducerRecord<String, String>> recordCaptor() {
        return (ArgumentCaptor<ProducerRecord<String, String>>) (ArgumentCaptor<?>) ArgumentCaptor.forClass(ProducerRecord.class);
    }

    private double dropped(String reason) {
        Counter counter = registry.find("analytics.events.dropped").tag("reason", reason).counter();
        return counter == null ? 0 : counter.count();
    }

    private double offered() {
        Counter counter = registry.find("analytics.events.offered").counter();
        return counter == null ? 0 : counter.count();
    }

    private double publishErrors() {
        return registry.find("analytics.publish.errors").counters().stream().mapToDouble(Counter::count).sum();
    }
}
