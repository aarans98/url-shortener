package com.urlshortener.factory;

import com.urlshortener.AppConfig;
import com.urlshortener.analytics.AnalyticsKafkaConfig;
import com.urlshortener.analytics.AnalyticsPublisher;
import com.urlshortener.analytics.AnalyticsSettings;
import com.urlshortener.analytics.KafkaAnalyticsPublisher;
import com.urlshortener.analytics.NoOpAnalyticsPublisher;
import com.urlshortener.events.util.VisitorHasher;
import com.urlshortener.instrumentation.InstrumentationService;
import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringSerializer;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Properties;

public final class AnalyticsFactory {

    private static final int DELIVERY_TIMEOUT_MS = 5_000;
    private static final int REQUEST_TIMEOUT_MS = 2_000;
    private static final int MAX_BLOCK_MS = 2_000;

    private AnalyticsFactory() {
    }

    public static AnalyticsPublisher create(AppConfig config, InstrumentationService instrumentation, Clock clock) {
        AnalyticsSettings settings = config.analytics();
        if (!settings.enabled()) {
            return new NoOpAnalyticsPublisher();
        }
        AnalyticsKafkaConfig kafka = config.analyticsKafka();
        Producer<String, String> producer = new KafkaProducer<>(producerProperties(kafka));
        VisitorHasher hasher = new VisitorHasher(settings.visitorHashSecret().getBytes(StandardCharsets.UTF_8));
        return new KafkaAnalyticsPublisher(
                producer, kafka.topic(), settings.queueCapacity(), clock, hasher, instrumentation);
    }

    private static Properties producerProperties(AnalyticsKafkaConfig kafka) {
        Properties properties = new Properties();
        properties.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.bootstrap());
        properties.put(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG, kafka.securityProtocol());
        properties.put(ProducerConfig.ACKS_CONFIG, kafka.acks());
        properties.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        properties.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        properties.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        properties.put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, DELIVERY_TIMEOUT_MS);
        properties.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, REQUEST_TIMEOUT_MS);
        properties.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, MAX_BLOCK_MS);
        return properties;
    }
}
