package com.urlshortener.analytics;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AnalyticsKafkaConfigTest {

    @Test
    void appliesLocalDefaults() {
        AnalyticsKafkaConfig config = AnalyticsKafkaConfig.fromMap(Map.of());

        assertThat(config).isEqualTo(new AnalyticsKafkaConfig(
                "localhost:9092", "url-events", "url-events.dlq", "all", "PLAINTEXT"));
    }

    @Test
    void readsAndTrimsEveryValue() {
        AnalyticsKafkaConfig config = AnalyticsKafkaConfig.fromMap(Map.of(
                "ANALYTICS_KAFKA_BOOTSTRAP", " broker-a:9092,broker-b:9093 ",
                "ANALYTICS_KAFKA_TOPIC", " events.v1 ",
                "ANALYTICS_KAFKA_DLQ_TOPIC", "events_v1-dlq",
                "ANALYTICS_KAFKA_ACKS", " all ",
                "ANALYTICS_KAFKA_SECURITY_PROTOCOL", " PLAINTEXT "));

        assertThat(config.bootstrap()).isEqualTo("broker-a:9092,broker-b:9093");
        assertThat(config.topic()).isEqualTo("events.v1");
        assertThat(config.dlqTopic()).isEqualTo("events_v1-dlq");
        assertThat(config.acks()).isEqualTo("all");
        assertThat(config.securityProtocol()).isEqualTo("PLAINTEXT");
    }

    @Test
    void treatsBlankAndNullValuesAsUnset() {
        Map<String, String> environment = new HashMap<>();
        environment.put("ANALYTICS_KAFKA_BOOTSTRAP", "  ");
        environment.put("ANALYTICS_KAFKA_TOPIC", null);

        AnalyticsKafkaConfig config = AnalyticsKafkaConfig.fromMap(environment);

        assertThat(config.bootstrap()).isEqualTo("localhost:9092");
        assertThat(config.topic()).isEqualTo("url-events");
    }

    @Test
    void rejectsMalformedBootstrapServers() {
        assertInvalid("ANALYTICS_KAFKA_BOOTSTRAP", "localhost");
        assertInvalid("ANALYTICS_KAFKA_BOOTSTRAP", "localhost:port");
        assertInvalid("ANALYTICS_KAFKA_BOOTSTRAP", "localhost:9092,");
        assertInvalid("ANALYTICS_KAFKA_BOOTSTRAP", "bad host:9092");
    }

    @Test
    void rejectsIllegalTopicNames() {
        assertInvalid("ANALYTICS_KAFKA_TOPIC", "bad topic");
        assertInvalid("ANALYTICS_KAFKA_TOPIC", "x".repeat(250));
        assertInvalid("ANALYTICS_KAFKA_DLQ_TOPIC", "dlq/topic");
    }

    @Test
    void rejectsDlqTopicEqualToMainTopic() {
        assertThatThrownBy(() -> AnalyticsKafkaConfig.fromMap(Map.of(
                "ANALYTICS_KAFKA_TOPIC", "same",
                "ANALYTICS_KAFKA_DLQ_TOPIC", "same")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ANALYTICS_KAFKA_DLQ_TOPIC")
                .hasMessageContaining("must differ");
    }

    @Test
    void rejectsAcksOtherThanAll() {
        assertInvalid("ANALYTICS_KAFKA_ACKS", "1");
        assertInvalid("ANALYTICS_KAFKA_ACKS", "-1");
    }

    @Test
    void rejectsSecurityProtocolOtherThanPlaintext() {
        assertInvalid("ANALYTICS_KAFKA_SECURITY_PROTOCOL", "SASL_SSL");
    }

    private static void assertInvalid(String key, String value) {
        assertThatThrownBy(() -> AnalyticsKafkaConfig.fromMap(Map.of(key, value)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(key);
    }
}
