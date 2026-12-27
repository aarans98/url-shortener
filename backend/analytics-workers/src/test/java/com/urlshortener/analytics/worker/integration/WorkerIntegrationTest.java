package com.urlshortener.analytics.worker.integration;

import com.urlshortener.analytics.db.AnalyticsDataSourceFactory;
import com.urlshortener.analytics.db.AnalyticsDatabase;
import com.urlshortener.analytics.db.AnalyticsDbConfig;
import com.urlshortener.analytics.worker.BatchProcessor;
import com.urlshortener.analytics.worker.SourceRecord;
import com.urlshortener.analytics.worker.WorkerConfig;
import com.urlshortener.analytics.worker.WorkerLoop;
import com.urlshortener.analytics.worker.instrumentation.InstrumentationService;
import com.urlshortener.analytics.worker.kafka.KafkaBatchSource;
import com.urlshortener.analytics.worker.kafka.KafkaDeadLetterSink;
import com.urlshortener.analytics.worker.repository.JdbiEventRepository;
import com.urlshortener.analytics.worker.testdata.EventJson;
import com.urlshortener.analytics.worker.testdata.TimescaleDatabase;
import com.zaxxer.hikari.HikariDataSource;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
class WorkerIntegrationTest {

    private static final String GROUP_ID = "analytics-workers";
    private static final Duration TIMEOUT = Duration.ofSeconds(60);

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = TimescaleDatabase.newContainer();

    @Container
    private static final KafkaContainer KAFKA = kafkaContainer();

    private static HikariDataSource dataSource;
    private static String bootstrap;

    @BeforeAll
    static void migrateAndConnect() {
        AnalyticsDbConfig config = new AnalyticsDbConfig(TimescaleDatabase.jdbcUrl(POSTGRES), 90);
        new AnalyticsDatabase(config).migrate();
        dataSource = AnalyticsDataSourceFactory.create(config);
        bootstrap = KAFKA.getBootstrapServers().replace("PLAINTEXT://", "");
    }

    private static KafkaContainer kafkaContainer() {
        KafkaContainer kafka = new KafkaContainer(DockerImageName.parse("apache/kafka:3.8.0"));
        String javaToolOptions = System.getenv("KAFKA_JAVA_TOOL_OPTIONS");
        return javaToolOptions == null || javaToolOptions.isBlank()
                ? kafka
                : kafka.withEnv("JAVA_TOOL_OPTIONS", javaToolOptions);
    }

    @AfterAll
    static void closePool() {
        dataSource.close();
    }

    @BeforeEach
    void truncateTables() throws SQLException {
        execute("TRUNCATE analytics_events, analytics_links");
    }

    @Test
    void validEventsAreStoredAndOffsetsCommitted() throws Exception {
        String topic = createTopic("events");
        String dlq = createTopic("events-dlq");
        produce(topic,
                EventJson.created(EventJson.newEventId(), "aB3xY"),
                EventJson.redirected(EventJson.newEventId(), "aB3xY"),
                EventJson.notFound(EventJson.newEventId(), "zZ9yY"));
        SimpleMeterRegistry registry = new SimpleMeterRegistry();

        try (RunningWorker worker = RunningWorker.start(topic, dlq, registry)) {
            awaitTrue(() -> registry.counter("analytics.worker.inserted").count() == 3.0);
            awaitTrue(() -> committedOffset(topic) == 3L);
        }

        assertThat(scalar("SELECT count(*) FROM analytics_events")).isEqualTo(3L);
        assertThat(scalar("SELECT count(*) FROM analytics_links")).isEqualTo(1L);
        assertThat(registry.counter("analytics.worker.conflicts").count()).isZero();
    }

    @Test
    void invalidRecordIsDeadLetteredWithReasonHeaderAndValidRecordIsStored() throws Exception {
        String topic = createTopic("events");
        String dlq = createTopic("events-dlq");
        produce(topic, "not json", EventJson.notFound(EventJson.newEventId(), "zZ9yY"));
        SimpleMeterRegistry registry = new SimpleMeterRegistry();

        try (RunningWorker worker = RunningWorker.start(topic, dlq, registry)) {
            awaitTrue(() -> registry.counter("analytics.dlq", "reason", "invalid_event").count() == 1.0);
            List<ConsumerRecord<String, String>> letters = readAll(dlq, 1);

            assertThat(letters).singleElement().satisfies(letter -> {
                assertThat(letter.value()).isEqualTo("not json");
                assertThat(header(letter, "reason")).isEqualTo("invalid_event");
                assertThat(header(letter, "detail")).startsWith("malformed JSON");
            });
        }

        assertThat(scalar("SELECT count(*) FROM analytics_events")).isEqualTo(1L);
    }

    @Test
    void crashAfterDatabaseCommitReplaysWithoutDuplicates() throws Exception {
        String topic = createTopic("events");
        String dlq = createTopic("events-dlq");
        String eventId = EventJson.newEventId();
        produce(topic, EventJson.redirected(eventId, "aB3xY"));
        WorkerConfig config = config(topic, dlq);

        try (KafkaConsumer<String, String> crashing = new KafkaConsumer<>(config.consumerProperties());
             KafkaProducer<String, String> producer = new KafkaProducer<>(config.producerProperties())) {
            List<SourceRecord> batch = pollUntilNonEmpty(new KafkaBatchSource(crashing, topic));
            new BatchProcessor(new JdbiEventRepository(dataSource), new KafkaDeadLetterSink(producer, dlq),
                    new InstrumentationService(new SimpleMeterRegistry()), 0, 0).process(batch);
        }
        assertThat(scalar("SELECT count(*) FROM analytics_events")).isEqualTo(1L);

        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        try (RunningWorker worker = RunningWorker.start(topic, dlq, registry)) {
            awaitTrue(() -> registry.counter("analytics.worker.conflicts").count() == 1.0);
            awaitTrue(() -> committedOffset(topic) == 1L);
        }

        assertThat(scalar("SELECT count(*) FROM analytics_events WHERE event_id = ?::uuid", eventId)).isEqualTo(1L);
        assertThat(registry.counter("analytics.worker.inserted").count()).isZero();
    }

    private static WorkerConfig config(String topic, String dlq) {
        return WorkerConfig.fromMap(Map.of(
                "ANALYTICS_KAFKA_BOOTSTRAP", bootstrap,
                "ANALYTICS_KAFKA_TOPIC", topic,
                "ANALYTICS_KAFKA_DLQ_TOPIC", dlq,
                "ANALYTICS_WORKER_RETRY_BACKOFF_MS", "0"));
    }

    private static String createTopic(String prefix) throws Exception {
        String name = prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
        try (Admin admin = Admin.create(Map.of("bootstrap.servers", bootstrap))) {
            admin.createTopics(List.of(new NewTopic(name, 1, (short) 1))).all().get(30, TimeUnit.SECONDS);
        }
        return name;
    }

    private static void produce(String topic, String... values) throws Exception {
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap,
                ProducerConfig.ACKS_CONFIG, "all",
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class))) {
            for (String value : values) {
                producer.send(new ProducerRecord<>(topic, "key", value)).get();
            }
        }
    }

    private static List<ConsumerRecord<String, String>> readAll(String topic, int expected) {
        List<ConsumerRecord<String, String>> records = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap,
                ConsumerConfig.GROUP_ID_CONFIG, "reader-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class))) {
            consumer.subscribe(List.of(topic));
            awaitTrue(() -> {
                consumer.poll(Duration.ofMillis(200)).forEach(records::add);
                return records.size() >= expected;
            });
        }
        return records;
    }

    private static List<SourceRecord> pollUntilNonEmpty(KafkaBatchSource source) {
        long deadline = System.nanoTime() + TIMEOUT.toNanos();
        while (System.nanoTime() < deadline) {
            List<SourceRecord> batch = source.poll();
            if (!batch.isEmpty()) {
                return batch;
            }
        }
        throw new AssertionError("no records polled within " + TIMEOUT);
    }

    private static long committedOffset(String topic) {
        try (Admin admin = Admin.create(Map.of("bootstrap.servers", bootstrap))) {
            Map<TopicPartition, OffsetAndMetadata> offsets =
                    admin.listConsumerGroupOffsets(GROUP_ID).partitionsToOffsetAndMetadata().get();
            OffsetAndMetadata offset = offsets.get(new TopicPartition(topic, 0));
            return offset == null ? -1L : offset.offset();
        } catch (Exception exception) {
            return -1L;
        }
    }

    private static String header(ConsumerRecord<String, String> record, String name) {
        return new String(record.headers().lastHeader(name).value(), StandardCharsets.UTF_8);
    }

    private static void awaitTrue(BooleanSupplier condition) {
        long deadline = System.nanoTime() + TIMEOUT.toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("condition not met within " + TIMEOUT);
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new AssertionError("interrupted while waiting", exception);
            }
        }
    }

    private static void execute(String sql) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.execute();
        }
    }

    private static Object scalar(String sql, Object... params) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                statement.setObject(i + 1, params[i]);
            }
            try (ResultSet rows = statement.executeQuery()) {
                rows.next();
                return rows.getObject(1);
            }
        }
    }

    private static final class RunningWorker implements AutoCloseable {

        private final WorkerLoop loop;
        private final Thread thread;
        private final KafkaConsumer<String, String> consumer;
        private final KafkaProducer<String, String> producer;

        private RunningWorker(WorkerLoop loop, Thread thread,
                              KafkaConsumer<String, String> consumer, KafkaProducer<String, String> producer) {
            this.loop = loop;
            this.thread = thread;
            this.consumer = consumer;
            this.producer = producer;
        }

        static RunningWorker start(String topic, String dlq, SimpleMeterRegistry registry) {
            WorkerConfig config = config(topic, dlq);
            KafkaConsumer<String, String> consumer = new KafkaConsumer<>(config.consumerProperties());
            KafkaProducer<String, String> producer = new KafkaProducer<>(config.producerProperties());
            BatchProcessor processor = new BatchProcessor(
                    new JdbiEventRepository(dataSource),
                    new KafkaDeadLetterSink(producer, dlq),
                    new InstrumentationService(registry),
                    config.maxDbRetries(),
                    config.retryBackoffMillis());
            WorkerLoop loop = new WorkerLoop(new KafkaBatchSource(consumer, topic), processor);
            Thread thread = new Thread(loop::run, "worker-" + topic);
            thread.start();
            return new RunningWorker(loop, thread, consumer, producer);
        }

        @Override
        public void close() throws InterruptedException {
            loop.stop();
            thread.join(TIMEOUT.toMillis());
            producer.close();
            consumer.close();
        }
    }
}
