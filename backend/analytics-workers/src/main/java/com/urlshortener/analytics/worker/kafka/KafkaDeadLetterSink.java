package com.urlshortener.analytics.worker.kafka;

import com.urlshortener.analytics.worker.deadletter.DeadLetter;
import com.urlshortener.analytics.worker.deadletter.DeadLetterException;
import com.urlshortener.analytics.worker.deadletter.DeadLetterSink;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerRecord;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class KafkaDeadLetterSink implements DeadLetterSink {

    private static final Duration SEND_TIMEOUT = Duration.ofSeconds(30);

    private final Producer<String, String> producer;
    private final String topic;

    public KafkaDeadLetterSink(Producer<String, String> producer, String topic) {
        this.producer = producer;
        this.topic = topic;
    }

    @Override
    public void publish(List<DeadLetter> letters) {
        for (DeadLetter letter : letters) {
            send(letter);
        }
    }

    private void send(DeadLetter letter) {
        ProducerRecord<String, String> record =
                new ProducerRecord<>(topic, letter.source().key(), letter.source().value());
        record.headers().add("reason", bytes(letter.reason().label()));
        record.headers().add("detail", bytes(letter.detail()));
        try {
            producer.send(record).get(SEND_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (ExecutionException | TimeoutException exception) {
            throw new DeadLetterException("failed to publish dead letter to " + topic, exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new DeadLetterException("interrupted while publishing dead letter to " + topic, exception);
        }
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }
}
