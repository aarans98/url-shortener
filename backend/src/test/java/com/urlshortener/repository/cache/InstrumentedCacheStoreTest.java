package com.urlshortener.repository.cache;

import com.urlshortener.metrics.InstrumentationService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class InstrumentedCacheStoreTest {

    private SimpleMeterRegistry registry;
    private InstrumentedCacheStore cache;
    private RecordingCache delegate;

    @BeforeEach
    void setUp() {
        registry = new SimpleMeterRegistry();
        delegate = new RecordingCache();
        cache = new InstrumentedCacheStore(delegate, new InstrumentationService(registry));
    }

    @Test
    void recordsCacheHitsAndTheirLatency() {
        delegate.value = Optional.of("https://example.com");

        assertThat(cache.get("url:test")).contains("https://example.com");

        assertThat(counter("urlshortener.cache.requests", "hit").count()).isEqualTo(1.0);
        assertThat(timer("urlshortener.cache.request.duration", "hit").count()).isEqualTo(1);
        assertThat(delegate.lastGetKey).isEqualTo("url:test");
    }

    @Test
    void recordsCacheMissesAndTheirLatency() {
        delegate.value = Optional.empty();

        assertThat(cache.get("url:missing")).isEmpty();

        assertThat(counter("urlshortener.cache.requests", "miss").count()).isEqualTo(1.0);
        assertThat(timer("urlshortener.cache.request.duration", "miss").count()).isEqualTo(1);
    }

    @Test
    void delegatesWritesDeletesPingsAndCloseWithoutInstrumentingThem() {
        cache.put("url:test", "https://example.com", Duration.ofMinutes(5));
        cache.delete("url:test");
        cache.ping();
        cache.close();

        assertThat(delegate.putKey).isEqualTo("url:test");
        assertThat(delegate.putValue).isEqualTo("https://example.com");
        assertThat(delegate.putTtl).isEqualTo(Duration.ofMinutes(5));
        assertThat(delegate.deletedKey).isEqualTo("url:test");
        assertThat(delegate.pinged).isTrue();
        assertThat(delegate.closed).isTrue();
        assertThat(registry.find("urlshortener.cache.requests").counter()).isNull();
    }

    private Counter counter(String name, String result) {
        return registry.get(name).tags("operation", "get", "result", result).counter();
    }

    private Timer timer(String name, String result) {
        return registry.get(name).tags("operation", "get", "result", result).timer();
    }

    private static final class RecordingCache implements CacheStore {

        private Optional<String> value = Optional.empty();
        private String lastGetKey;
        private String putKey;
        private String putValue;
        private Duration putTtl;
        private String deletedKey;
        private boolean pinged;
        private boolean closed;

        @Override
        public Optional<String> get(String key) {
            lastGetKey = key;
            return value;
        }

        @Override
        public void put(String key, String value, Duration ttl) {
            this.putKey = key;
            this.putValue = value;
            this.putTtl = ttl;
        }

        @Override
        public void delete(String key) {
            this.deletedKey = key;
        }

        @Override
        public boolean ping() {
            pinged = true;
            return true;
        }

        @Override
        public void close() {
            closed = true;
        }
    }
}
