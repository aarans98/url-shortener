package com.urlshortener.analytics.worker.kafka;

import com.urlshortener.analytics.worker.SourceRecord;
import com.urlshortener.analytics.worker.deadletter.DeadLetter;
import com.urlshortener.analytics.worker.deadletter.DeadLetterException;
import org.apache.kafka.clients.producer.MockProducer;
import org.apache.kafka.clients.producer.Partitioner;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.Cluster;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KafkaDeadLetterSinkTest {

    private static final String DLQ = "url-events.dlq";

    @Test
    void publishesKeyValueAndReasonDetailHeaders() {
        MockProducer<String, String> producer = autoCompleting();

        new KafkaDeadLetterSink(producer, DLQ).publish(List.of(letter("k", "bad payload",
                DeadLetter.Reason.INVALID_EVENT, "malformed JSON: x")));

        ProducerRecord<String, String> sent = producer.history().get(0);
        assertThat(sent.topic()).isEqualTo(DLQ);
        assertThat(sent.key()).isEqualTo("k");
        assertThat(sent.value()).isEqualTo("bad payload");
        assertThat(header(sent, "reason")).isEqualTo("invalid_event");
        assertThat(header(sent, "detail")).isEqualTo("malformed JSON: x");
    }

    @Test
    void publishesEveryLetterInOrder() {
        MockProducer<String, String> producer = autoCompleting();

        new KafkaDeadLetterSink(producer, DLQ).publish(List.of(
                letter("a", "1", DeadLetter.Reason.INVALID_EVENT, "d1"),
                letter("b", "2", DeadLetter.Reason.DB_UNAVAILABLE, "d2")));

        assertThat(producer.history()).extracting(ProducerRecord::key).containsExactly("a", "b");
        assertThat(header(producer.history().get(1), "reason")).isEqualTo("db_unavailable");
    }

    @Test
    void emptyBatchSendsNothing() {
        MockProducer<String, String> producer = autoCompleting();

        new KafkaDeadLetterSink(producer, DLQ).publish(List.of());

        assertThat(producer.history()).isEmpty();
    }

    @Test
    void brokerFailureIsWrappedInDeadLetterException() throws Exception {
        MockProducer<String, String> producer = producer(false);
        KafkaDeadLetterSink sink = new KafkaDeadLetterSink(producer, DLQ);
        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<?> publishing = executor.submit(() ->
                    sink.publish(List.of(letter("k", "v", DeadLetter.Reason.DB_UNAVAILABLE, "down"))));
            awaitSent(producer);

            producer.errorNext(new RuntimeException("broker unavailable"));

            assertThatThrownBy(() -> publishing.get(5, TimeUnit.SECONDS))
                    .hasCauseInstanceOf(DeadLetterException.class)
                    .hasRootCauseMessage("broker unavailable");
        }
    }

    @Test
    void interruptWhileAwaitingAckRestoresFlagAndWrapsException() {
        MockProducer<String, String> producer = producer(false);
        KafkaDeadLetterSink sink = new KafkaDeadLetterSink(producer, DLQ);
        Thread.currentThread().interrupt();
        try {
            assertThatThrownBy(() -> sink.publish(List.of(letter("k", "v", DeadLetter.Reason.INVALID_EVENT, "d"))))
                    .isInstanceOf(DeadLetterException.class)
                    .hasMessage("interrupted while publishing dead letter to " + DLQ)
                    .hasCauseInstanceOf(InterruptedException.class);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    private static MockProducer<String, String> autoCompleting() {
        return producer(true);
    }

    private static MockProducer<String, String> producer(boolean autoComplete) {
        return new MockProducer<>(autoComplete, new SinglePartition(), new StringSerializer(), new StringSerializer());
    }

    private static final class SinglePartition implements Partitioner {

        @Override
        public int partition(String topic, Object key, byte[] keyBytes, Object value, byte[] valueBytes, Cluster cluster) {
            return 0;
        }

        @Override
        public void configure(Map<String, ?> configs) {
        }

        @Override
        public void close() {
        }
    }

    private static DeadLetter letter(String key, String value, DeadLetter.Reason reason, String detail) {
        return new DeadLetter(new SourceRecord(key, value), reason, detail);
    }

    private static String header(ProducerRecord<String, String> record, String name) {
        return new String(record.headers().lastHeader(name).value(), StandardCharsets.UTF_8);
    }

    private static void awaitSent(MockProducer<String, String> producer) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (producer.history().isEmpty()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("dead letter was never handed to the producer");
            }
            Thread.sleep(5);
        }
    }
}
