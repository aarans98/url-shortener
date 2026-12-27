package com.urlshortener.analytics;

import java.util.Map;
import java.util.regex.Pattern;

import static com.urlshortener.constants.ConfigConstants.ANALYTICS_KAFKA_ACKS;
import static com.urlshortener.constants.ConfigConstants.ANALYTICS_KAFKA_BOOTSTRAP;
import static com.urlshortener.constants.ConfigConstants.ANALYTICS_KAFKA_DLQ_TOPIC;
import static com.urlshortener.constants.ConfigConstants.ANALYTICS_KAFKA_SECURITY_PROTOCOL;
import static com.urlshortener.constants.ConfigConstants.ANALYTICS_KAFKA_TOPIC;

public record AnalyticsKafkaConfig(
        String bootstrap,
        String topic,
        String dlqTopic,
        String acks,
        String securityProtocol
) {

    private static final String ACKS_ALL = "all";
    private static final String PLAINTEXT = "PLAINTEXT";
    private static final Pattern BOOTSTRAP = Pattern.compile("[^,:\\s]+:\\d{1,5}(,[^,:\\s]+:\\d{1,5})*");
    private static final Pattern TOPIC_NAME = Pattern.compile("[A-Za-z0-9._-]{1,249}");

    public AnalyticsKafkaConfig {
        requireMatch(ANALYTICS_KAFKA_BOOTSTRAP, bootstrap, BOOTSTRAP);
        requireMatch(ANALYTICS_KAFKA_TOPIC, topic, TOPIC_NAME);
        requireMatch(ANALYTICS_KAFKA_DLQ_TOPIC, dlqTopic, TOPIC_NAME);
        if (topic.equals(dlqTopic)) {
            throw new IllegalArgumentException(
                    "Environment variable " + ANALYTICS_KAFKA_DLQ_TOPIC + " must differ from " + ANALYTICS_KAFKA_TOPIC);
        }
        if (!ACKS_ALL.equals(acks)) {
            throw new IllegalArgumentException("Environment variable " + ANALYTICS_KAFKA_ACKS + " must be " + ACKS_ALL);
        }
        if (!PLAINTEXT.equals(securityProtocol)) {
            throw new IllegalArgumentException(
                    "Environment variable " + ANALYTICS_KAFKA_SECURITY_PROTOCOL + " must be " + PLAINTEXT);
        }
    }

    public static AnalyticsKafkaConfig fromMap(Map<String, String> environment) {
        return new AnalyticsKafkaConfig(
                env(environment, ANALYTICS_KAFKA_BOOTSTRAP, "localhost:9092"),
                env(environment, ANALYTICS_KAFKA_TOPIC, "url-events"),
                env(environment, ANALYTICS_KAFKA_DLQ_TOPIC, "url-events.dlq"),
                env(environment, ANALYTICS_KAFKA_ACKS, ACKS_ALL),
                env(environment, ANALYTICS_KAFKA_SECURITY_PROTOCOL, PLAINTEXT)
        );
    }

    private static String env(Map<String, String> environment, String name, String defaultValue) {
        String value = environment.get(name);
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }

    private static void requireMatch(String name, String value, Pattern pattern) {
        if (value == null || !pattern.matcher(value).matches()) {
            throw new IllegalArgumentException("Environment variable " + name + " has an invalid value");
        }
    }
}
