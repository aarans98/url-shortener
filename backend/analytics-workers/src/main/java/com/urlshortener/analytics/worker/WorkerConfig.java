package com.urlshortener.analytics.worker;

import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;

import java.util.Map;
import java.util.regex.Pattern;

public record WorkerConfig(
        String bootstrapServers,
        String topic,
        String dlqTopic,
        String acks,
        String securityProtocol,
        int batchSize,
        int maxDbRetries,
        long retryBackoffMillis
) {

    public static final String GROUP_ID = "analytics-workers";

    private static final String ENV_BOOTSTRAP = "ANALYTICS_KAFKA_BOOTSTRAP";
    private static final String ENV_TOPIC = "ANALYTICS_KAFKA_TOPIC";
    private static final String ENV_DLQ_TOPIC = "ANALYTICS_KAFKA_DLQ_TOPIC";
    private static final String ENV_ACKS = "ANALYTICS_KAFKA_ACKS";
    private static final String ENV_SECURITY_PROTOCOL = "ANALYTICS_KAFKA_SECURITY_PROTOCOL";
    private static final String ENV_BATCH_SIZE = "ANALYTICS_WORKER_BATCH_SIZE";
    private static final String ENV_MAX_DB_RETRIES = "ANALYTICS_WORKER_MAX_DB_RETRIES";
    private static final String ENV_RETRY_BACKOFF_MS = "ANALYTICS_WORKER_RETRY_BACKOFF_MS";

    private static final String ACKS_ALL = "all";
    private static final String PLAINTEXT = "PLAINTEXT";
    private static final Pattern BOOTSTRAP = Pattern.compile("[^,:\\s]+:\\d{1,5}(,[^,:\\s]+:\\d{1,5})*");
    private static final Pattern TOPIC_NAME = Pattern.compile("[A-Za-z0-9._-]{1,249}");

    public WorkerConfig {
        requireMatch(ENV_BOOTSTRAP, bootstrapServers, BOOTSTRAP);
        requireMatch(ENV_TOPIC, topic, TOPIC_NAME);
        requireMatch(ENV_DLQ_TOPIC, dlqTopic, TOPIC_NAME);
        if (topic.equals(dlqTopic)) {
            throw new IllegalArgumentException("Environment variable " + ENV_DLQ_TOPIC + " must differ from " + ENV_TOPIC);
        }
        if (!ACKS_ALL.equals(acks)) {
            throw new IllegalArgumentException("Environment variable " + ENV_ACKS + " must be " + ACKS_ALL);
        }
        if (!PLAINTEXT.equals(securityProtocol)) {
            throw new IllegalArgumentException("Environment variable " + ENV_SECURITY_PROTOCOL + " must be " + PLAINTEXT);
        }
        requireRange(ENV_BATCH_SIZE, batchSize, 1, 10_000);
        requireRange(ENV_MAX_DB_RETRIES, maxDbRetries, 0, 10);
        requireRange(ENV_RETRY_BACKOFF_MS, retryBackoffMillis, 0, 60_000);
    }

    public static WorkerConfig fromMap(Map<String, String> env) {
        return new WorkerConfig(
                env(env, ENV_BOOTSTRAP, "localhost:9092"),
                env(env, ENV_TOPIC, "url-events"),
                env(env, ENV_DLQ_TOPIC, "url-events.dlq"),
                env(env, ENV_ACKS, ACKS_ALL),
                env(env, ENV_SECURITY_PROTOCOL, PLAINTEXT),
                Math.toIntExact(longSetting(env, ENV_BATCH_SIZE, 500)),
                Math.toIntExact(longSetting(env, ENV_MAX_DB_RETRIES, 3)),
                longSetting(env, ENV_RETRY_BACKOFF_MS, 500)
        );
    }

    public Map<String, Object> consumerProperties() {
        return Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers,
                ConsumerConfig.GROUP_ID_CONFIG, GROUP_ID,
                ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false,
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.MAX_POLL_RECORDS_CONFIG, batchSize,
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                CommonClientConfigs.SECURITY_PROTOCOL_CONFIG, securityProtocol
        );
    }

    public Map<String, Object> producerProperties() {
        return Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers,
                ProducerConfig.ACKS_CONFIG, acks,
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                CommonClientConfigs.SECURITY_PROTOCOL_CONFIG, securityProtocol
        );
    }

    private static String env(Map<String, String> env, String name, String defaultValue) {
        String value = env.get(name);
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }

    private static long longSetting(Map<String, String> env, String name, long defaultValue) {
        String value = env(env, name, null);
        if (value == null) {
            return defaultValue;
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Environment variable " + name + " must be an integer", exception);
        }
    }

    private static void requireMatch(String name, String value, Pattern pattern) {
        if (value == null || !pattern.matcher(value).matches()) {
            throw new IllegalArgumentException("Environment variable " + name + " has an invalid value");
        }
    }

    private static void requireRange(String name, long value, long min, long max) {
        if (value < min || value > max) {
            throw new IllegalArgumentException(
                    "Environment variable " + name + " must be between " + min + " and " + max);
        }
    }
}
