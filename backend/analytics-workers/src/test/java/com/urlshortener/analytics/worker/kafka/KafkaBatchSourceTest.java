package com.urlshortener.analytics.worker.kafka;

import com.urlshortener.analytics.worker.SourceRecord;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.MockConsumer;
import org.apache.kafka.clients.consumer.OffsetResetStrategy;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class KafkaBatchSourceTest {

    private static final String TOPIC = "url-events";
    private static final TopicPartition PARTITION = new TopicPartition(TOPIC, 0);

    private final MockConsumer<String, String> consumer = new MockConsumer<>(OffsetResetStrategy.EARLIEST);

    @Test
    void subscribesToConfiguredTopic() {
        new KafkaBatchSource(consumer, TOPIC);

        assertThat(consumer.subscription()).containsExactly(TOPIC);
    }

    @Test
    void pollMapsKeyAndValueOfEachRecordInOrder() {
        KafkaBatchSource source = assignedSource();
        consumer.addRecord(record(0, "k1", "v1"));
        consumer.addRecord(record(1, null, "v2"));

        assertThat(source.poll()).containsExactly(new SourceRecord("k1", "v1"), new SourceRecord(null, "v2"));
    }

    @Test
    void pollWithoutRecordsReturnsEmptyList() {
        assertThat(assignedSource().poll()).isEmpty();
    }

    @Test
    void commitStoresNextOffsetAfterPolledRecords() {
        KafkaBatchSource source = assignedSource();
        consumer.addRecord(record(0, "k", "v"));
        consumer.addRecord(record(1, "k", "v"));
        source.poll();

        source.commit();

        assertThat(consumer.committed(Set.of(PARTITION)).get(PARTITION).offset()).isEqualTo(2L);
    }

    private KafkaBatchSource assignedSource() {
        KafkaBatchSource source = new KafkaBatchSource(consumer, TOPIC);
        consumer.rebalance(List.of(PARTITION));
        consumer.updateBeginningOffsets(Map.of(PARTITION, 0L));
        return source;
    }

    private static ConsumerRecord<String, String> record(long offset, String key, String value) {
        return new ConsumerRecord<>(TOPIC, 0, offset, key, value);
    }
}
