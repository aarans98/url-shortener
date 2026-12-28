package com.urlshortener.analytics.worker;

import com.urlshortener.analytics.db.AnalyticsDataSourceFactory;
import com.urlshortener.analytics.db.AnalyticsDatabase;
import com.urlshortener.analytics.db.AnalyticsDbConfig;
import com.urlshortener.analytics.worker.derive.DeriveConfig;
import com.urlshortener.analytics.worker.derive.DeriveJob;
import com.urlshortener.analytics.worker.derive.DeriveScheduler;
import com.urlshortener.analytics.worker.instrumentation.InstrumentationService;
import com.urlshortener.analytics.worker.kafka.KafkaBatchSource;
import com.urlshortener.analytics.worker.kafka.KafkaDeadLetterSink;
import com.urlshortener.analytics.worker.metrics.MetricsHttpServer;
import com.urlshortener.analytics.worker.repository.JdbiEventRepository;
import com.urlshortener.analytics.worker.storage.RawStoreMonitor;
import com.zaxxer.hikari.HikariDataSource;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;

import java.io.IOException;
import java.time.Clock;
import java.util.Map;
import java.util.concurrent.Executors;

public final class Main {

    private static final int METRICS_PORT = 9464;

    private Main() {
    }

    public static void main(String[] args) throws IOException {
        Map<String, String> env = System.getenv();
        WorkerConfig config = WorkerConfig.fromMap(env);
        AnalyticsDbConfig dbConfig = AnalyticsDbConfig.fromMap(env);
        DeriveConfig deriveConfig = DeriveConfig.fromMap(env);
        new AnalyticsDatabase(dbConfig).bootstrap();

        PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        InstrumentationService instrumentation = new InstrumentationService(registry);
        try (MetricsHttpServer metricsServer = new MetricsHttpServer(METRICS_PORT, registry);
             HikariDataSource dataSource = AnalyticsDataSourceFactory.create(dbConfig);
             KafkaConsumer<String, String> consumer = new KafkaConsumer<>(config.consumerProperties());
             KafkaProducer<String, String> producer = new KafkaProducer<>(config.producerProperties())) {
            BatchProcessor processor = new BatchProcessor(
                    new JdbiEventRepository(dataSource),
                    new KafkaDeadLetterSink(producer, config.dlqTopic()),
                    instrumentation,
                    config.maxDbRetries(),
                    config.retryBackoffMillis());
            WorkerLoop loop = new WorkerLoop(new KafkaBatchSource(consumer, config.topic()), processor);
            DeriveJob deriveJob = new DeriveJob(dataSource, instrumentation, Clock.systemUTC(), deriveConfig.lookbackDays());
            try (DeriveScheduler deriveScheduler = new DeriveScheduler(deriveJob::run, deriveConfig.runAtUtc(),
                    Clock.systemUTC(), Executors.newSingleThreadScheduledExecutor());
                 RawStoreMonitor rawStoreMonitor = new RawStoreMonitor(dataSource, dbConfig.rawRetentionDays(),
                    instrumentation, Executors.newSingleThreadScheduledExecutor())) {
                deriveScheduler.start();
                rawStoreMonitor.start();
                Runtime.getRuntime().addShutdownHook(new Thread(loop::stop));
                loop.run();
            }
        }
    }
}
