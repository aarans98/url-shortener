package com.urlshortener.analytics.worker;

import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkerConfigTest {

    private static final String BOOTSTRAP = "ANALYTICS_KAFKA_BOOTSTRAP";
    private static final String TOPIC = "ANALYTICS_KAFKA_TOPIC";
    private static final String DLQ_TOPIC = "ANALYTICS_KAFKA_DLQ_TOPIC";
    private static final String ACKS = "ANALYTICS_KAFKA_ACKS";
    private static final String SECURITY = "ANALYTICS_KAFKA_SECURITY_PROTOCOL";
    private static final String BATCH_SIZE = "ANALYTICS_WORKER_BATCH_SIZE";
    private static final String MAX_RETRIES = "ANALYTICS_WORKER_MAX_DB_RETRIES";
    private static final String BACKOFF = "ANALYTICS_WORKER_RETRY_BACKOFF_MS";

    @Test
    void emptyEnvironmentUsesDefaults() {
        assertThat(WorkerConfig.fromMap(Map.of())).isEqualTo(new WorkerConfig(
                "localhost:9092", "url-events", "url-events.dlq", "all", "PLAINTEXT", 500, 3, 500));
    }

    @Test
    void valuesAreTrimmedAndBlankValuesFallBackToDefaults() {
        WorkerConfig config = WorkerConfig.fromMap(Map.of(BOOTSTRAP, "  broker:9092 ", TOPIC, "   "));

        assertThat(config.bootstrapServers()).isEqualTo("broker:9092");
        assertThat(config.topic()).isEqualTo("url-events");
    }

    @Test
    void integerSettingsAreParsed() {
        WorkerConfig config = WorkerConfig.fromMap(Map.of(BATCH_SIZE, "100", MAX_RETRIES, "5", BACKOFF, "250"));

        assertThat(config.batchSize()).isEqualTo(100);
        assertThat(config.maxDbRetries()).isEqualTo(5);
        assertThat(config.retryBackoffMillis()).isEqualTo(250L);
    }

    @Test
    void nonIntegerSettingIsRejected() {
        assertThatThrownBy(() -> WorkerConfig.fromMap(Map.of(BATCH_SIZE, "many")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Environment variable ANALYTICS_WORKER_BATCH_SIZE must be an integer")
                .hasCauseInstanceOf(NumberFormatException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"localhost", "bad host:9092", "host:99999x", ":9092"})
    void malformedBootstrapIsRejected(String value) {
        assertRejected(BOOTSTRAP, value, "Environment variable ANALYTICS_KAFKA_BOOTSTRAP has an invalid value");
    }

    @Test
    void multipleBootstrapServersAreAccepted() {
        WorkerConfig config = WorkerConfig.fromMap(Map.of(BOOTSTRAP, "kafka-1:9092,kafka-2:9093"));

        assertThat(config.bootstrapServers()).isEqualTo("kafka-1:9092,kafka-2:9093");
    }

    @Test
    void nullBootstrapIsRejected() {
        assertThatThrownBy(() -> new WorkerConfig(null, "url-events", "url-events.dlq", "all", "PLAINTEXT", 1, 0, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Environment variable ANALYTICS_KAFKA_BOOTSTRAP has an invalid value");
    }

    @Test
    void invalidTopicNameIsRejected() {
        assertRejected(TOPIC, "bad/topic", "Environment variable ANALYTICS_KAFKA_TOPIC has an invalid value");
    }

    @Test
    void topicNameLongerThan249CharactersIsRejected() {
        assertRejected(TOPIC, "a".repeat(250), "Environment variable ANALYTICS_KAFKA_TOPIC has an invalid value");
    }

    @Test
    void topicNameOf249CharactersIsAccepted() {
        assertThat(WorkerConfig.fromMap(Map.of(TOPIC, "a".repeat(249))).topic()).hasSize(249);
    }

    @Test
    void invalidDeadLetterTopicNameIsRejected() {
        assertRejected(DLQ_TOPIC, "dlq topic", "Environment variable ANALYTICS_KAFKA_DLQ_TOPIC has an invalid value");
    }

    @Test
    void deadLetterTopicMustDifferFromSourceTopic() {
        assertRejected(DLQ_TOPIC, "url-events", "Environment variable ANALYTICS_KAFKA_DLQ_TOPIC must differ from ANALYTICS_KAFKA_TOPIC");
    }

    @Test
    void acksMustBeAll() {
        assertRejected(ACKS, "1", "Environment variable ANALYTICS_KAFKA_ACKS must be all");
    }

    @Test
    void securityProtocolMustBePlaintext() {
        assertRejected(SECURITY, "SSL", "Environment variable ANALYTICS_KAFKA_SECURITY_PROTOCOL must be PLAINTEXT");
    }

    @Test
    void batchSizeBoundsAreInclusive() {
        assertThat(WorkerConfig.fromMap(Map.of(BATCH_SIZE, "1")).batchSize()).isEqualTo(1);
        assertThat(WorkerConfig.fromMap(Map.of(BATCH_SIZE, "10000")).batchSize()).isEqualTo(10_000);
    }

    @Test
    void batchSizeOutsideRangeIsRejected() {
        assertRejected(BATCH_SIZE, "0", "Environment variable ANALYTICS_WORKER_BATCH_SIZE must be between 1 and 10000");
        assertRejected(BATCH_SIZE, "10001", "Environment variable ANALYTICS_WORKER_BATCH_SIZE must be between 1 and 10000");
    }

    @Test
    void maxDbRetriesBoundsAreInclusive() {
        assertThat(WorkerConfig.fromMap(Map.of(MAX_RETRIES, "0")).maxDbRetries()).isZero();
        assertThat(WorkerConfig.fromMap(Map.of(MAX_RETRIES, "10")).maxDbRetries()).isEqualTo(10);
    }

    @Test
    void maxDbRetriesOutsideRangeIsRejected() {
        assertRejected(MAX_RETRIES, "-1", "Environment variable ANALYTICS_WORKER_MAX_DB_RETRIES must be between 0 and 10");
        assertRejected(MAX_RETRIES, "11", "Environment variable ANALYTICS_WORKER_MAX_DB_RETRIES must be between 0 and 10");
    }

    @Test
    void retryBackoffBoundsAreInclusive() {
        assertThat(WorkerConfig.fromMap(Map.of(BACKOFF, "0")).retryBackoffMillis()).isZero();
        assertThat(WorkerConfig.fromMap(Map.of(BACKOFF, "60000")).retryBackoffMillis()).isEqualTo(60_000L);
    }

    @Test
    void retryBackoffOutsideRangeIsRejected() {
        assertRejected(BACKOFF, "-1", "Environment variable ANALYTICS_WORKER_RETRY_BACKOFF_MS must be between 0 and 60000");
        assertRejected(BACKOFF, "60001", "Environment variable ANALYTICS_WORKER_RETRY_BACKOFF_MS must be between 0 and 60000");
    }

    @Test
    void consumerPropertiesDisableAutoCommitAndReadFromEarliest() {
        Map<String, Object> props = WorkerConfig.fromMap(Map.of(BATCH_SIZE, "42")).consumerProperties();

        assertThat(props)
                .containsEntry(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, "localhost:9092")
                .containsEntry(ConsumerConfig.GROUP_ID_CONFIG, "analytics-workers")
                .containsEntry(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false)
                .containsEntry(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest")
                .containsEntry(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, 42)
                .containsEntry(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class)
                .containsEntry(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class)
                .containsEntry(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG, "PLAINTEXT");
    }

    @Test
    void producerPropertiesRequireAllAcksAndUseStringSerializers() {
        Map<String, Object> props = WorkerConfig.fromMap(Map.of()).producerProperties();

        assertThat(props)
                .containsEntry(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, "localhost:9092")
                .containsEntry(ProducerConfig.ACKS_CONFIG, "all")
                .containsEntry(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class)
                .containsEntry(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class)
                .containsEntry(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG, "PLAINTEXT");
    }

    private static void assertRejected(String name, String value, String message) {
        assertThatThrownBy(() -> WorkerConfig.fromMap(Map.of(name, value)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(message);
    }
}
