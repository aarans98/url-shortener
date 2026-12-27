package com.urlshortener.analytics;

import com.urlshortener.events.codec.LinkEventCodec;
import com.urlshortener.events.model.LinkEvent;
import com.urlshortener.events.util.VisitorHasher;
import com.urlshortener.instrumentation.InstrumentationService;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

public final class KafkaAnalyticsPublisher implements AnalyticsPublisher {

    private static final Logger LOGGER = LoggerFactory.getLogger(KafkaAnalyticsPublisher.class);
    private static final Duration FLUSH_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration SEND_TIMEOUT = Duration.ofSeconds(5);
    private static final int MAX_ATTEMPTS = 3;
    private static final long POLL_MILLIS = 50;
    private static final String EVENT_ID_MDC_KEY = "event_id";

    private final BlockingQueue<QueuedEvent> queue;
    private final Producer<String, String> producer;
    private final String topic;
    private final LinkEventBuilder builder;
    private final InstrumentationService instrumentation;
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final Thread worker;

    public KafkaAnalyticsPublisher(
            Producer<String, String> producer,
            String topic,
            int queueCapacity,
            Clock clock,
            VisitorHasher visitorHasher,
            InstrumentationService instrumentation
    ) {
        this.producer = producer;
        this.topic = topic;
        this.queue = new ArrayBlockingQueue<>(queueCapacity);
        this.builder = new LinkEventBuilder(clock, visitorHasher);
        this.instrumentation = instrumentation;
        instrumentation.analyticsQueueDepth(queue, Queue::size);
        this.worker = new Thread(this::runWorker, "analytics-producer");
        this.worker.setDaemon(true);
        this.worker.start();
    }

    @Override
    public void linkCreated(String shortCode, String owner, String destinationUrl) {
        offer(() -> builder.created(shortCode, owner, destinationUrl));
    }

    @Override
    public void linkRedirected(String shortCode, String destinationUrl, String ip, String userAgent) {
        offer(() -> builder.redirected(shortCode, destinationUrl, ip, userAgent));
    }

    @Override
    public void linkNotFound(String shortCode) {
        offer(() -> builder.notFound(shortCode));
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        awaitFlush();
        drainAsShutdown();
        producer.close(Duration.ZERO);
    }

    private void offer(Supplier<LinkEvent> eventFactory) {
        instrumentation.analyticsEventOffered();
        if (closed.get()) {
            instrumentation.analyticsEventDropped("shutdown");
            return;
        }
        LinkEvent event;
        try {
            event = eventFactory.get();
        } catch (RuntimeException exception) {
            LOGGER.warn("analytics event build failed", exception);
            instrumentation.analyticsEventDropped("build_failed");
            return;
        }
        Map<String, String> context = Objects.requireNonNullElse(MDC.getCopyOfContextMap(), Map.of());
        if (!queue.offer(new QueuedEvent(event, context))) {
            instrumentation.analyticsEventDropped("queue_full");
        }
    }

    private void awaitFlush() {
        try {
            worker.join(FLUSH_TIMEOUT.toMillis());
            if (worker.isAlive()) {
                worker.interrupt();
                worker.join();
            }
        } catch (InterruptedException exception) {
            worker.interrupt();
            Thread.currentThread().interrupt();
        }
    }

    private void runWorker() {
        try {
            while (!Thread.currentThread().isInterrupted()) {
                QueuedEvent queued = queue.poll(POLL_MILLIS, TimeUnit.MILLISECONDS);
                if (queued != null) {
                    publishWithContext(queued);
                } else if (closed.get()) {
                    return;
                }
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private void publishWithContext(QueuedEvent queued) throws InterruptedException {
        MDC.setContextMap(queued.context());
        MDC.put(EVENT_ID_MDC_KEY, queued.event().eventId());
        try {
            publish(queued.event());
        } finally {
            MDC.clear();
        }
    }

    private void publish(LinkEvent event) throws InterruptedException {
        ProducerRecord<String, String> record =
                new ProducerRecord<>(topic, event.eventId(), LinkEventCodec.toJson(event));
        long started = System.nanoTime();
        Throwable lastError = null;
        try {
            for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new InterruptedException();
                }
                lastError = sendOnce(record);
                if (lastError == null) {
                    instrumentation.analyticsPublished(Duration.ofNanos(System.nanoTime() - started));
                    LOGGER.debug("analytics event published event_type={} short_code={}", event.eventType(), event.shortCode());
                    return;
                }
            }
        } catch (InterruptedException exception) {
            instrumentation.analyticsEventDropped("shutdown");
            throw exception;
        }
        LOGGER.warn("analytics event publish failed after {} attempts", MAX_ATTEMPTS, lastError);
        instrumentation.analyticsEventDropped("publish_failed");
    }

    private Throwable sendOnce(ProducerRecord<String, String> record) throws InterruptedException {
        try {
            producer.send(record).get(SEND_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            return null;
        } catch (ExecutionException exception) {
            return recordPublishError(exception.getCause());
        } catch (TimeoutException | RuntimeException exception) {
            return recordPublishError(exception);
        }
    }

    private Throwable recordPublishError(Throwable error) {
        instrumentation.analyticsPublishError(error);
        return error;
    }

    private void drainAsShutdown() {
        while (queue.poll() != null) {
            instrumentation.analyticsEventDropped("shutdown");
        }
    }

    private record QueuedEvent(LinkEvent event, Map<String, String> context) {
    }
}
