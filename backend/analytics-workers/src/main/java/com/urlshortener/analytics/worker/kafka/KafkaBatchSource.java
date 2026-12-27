package com.urlshortener.analytics.worker.kafka;

import com.urlshortener.analytics.worker.EventSource;
import com.urlshortener.analytics.worker.SourceRecord;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

public final class KafkaBatchSource implements EventSource {

    private static final Duration POLL_TIMEOUT = Duration.ofSeconds(1);

    private final Consumer<String, String> consumer;

    public KafkaBatchSource(Consumer<String, String> consumer, String topic) {
        this.consumer = consumer;
        consumer.subscribe(List.of(topic));
    }

    @Override
    public List<SourceRecord> poll() {
        List<SourceRecord> records = new ArrayList<>();
        for (ConsumerRecord<String, String> record : consumer.poll(POLL_TIMEOUT)) {
            records.add(new SourceRecord(record.key(), record.value()));
        }
        return records;
    }

    @Override
    public void commit() {
        consumer.commitSync();
    }
}
