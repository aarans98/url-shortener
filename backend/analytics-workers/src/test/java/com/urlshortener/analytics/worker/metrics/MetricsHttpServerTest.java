package com.urlshortener.analytics.worker.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MetricsHttpServerTest {

    @Test
    void servesPrometheusTextAtMetricsPath() throws Exception {
        PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        Counter counter = registry.counter("analytics.worker.inserted");
        counter.increment(3);

        try (MetricsHttpServer server = new MetricsHttpServer(0, registry)) {
            HttpResponse<String> response = get(server.port(), "/metrics");

            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.headers().firstValue("Content-Type"))
                    .hasValue("text/plain; version=0.0.4; charset=utf-8");
            assertThat(response.body()).contains("analytics_worker_inserted_total 3.0");
        }
    }

    @Test
    void returnsNotFoundForOtherPaths() throws Exception {
        PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);

        try (MetricsHttpServer server = new MetricsHttpServer(0, registry)) {
            HttpResponse<String> response = get(server.port(), "/other");

            assertThat(response.statusCode()).isEqualTo(404);
        }
    }

    @Test
    void stopsAcceptingConnectionsAfterClose() throws Exception {
        PrometheusMeterRegistry registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        MetricsHttpServer server = new MetricsHttpServer(0, registry);
        int port = server.port();

        server.close();

        assertThatThrownBy(() -> get(port, "/metrics")).isInstanceOf(IOException.class);
    }

    private static HttpResponse<String> get(int port, String path) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).GET().build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }
}
