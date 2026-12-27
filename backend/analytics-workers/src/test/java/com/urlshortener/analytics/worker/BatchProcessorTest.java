package com.urlshortener.analytics.worker;

import com.urlshortener.analytics.worker.deadletter.DeadLetter;
import com.urlshortener.analytics.worker.deadletter.RecordingDeadLetters;
import com.urlshortener.analytics.worker.instrumentation.InstrumentationService;
import com.urlshortener.analytics.worker.repository.FakeEventRepository;
import com.urlshortener.analytics.worker.repository.WriteResult;
import com.urlshortener.analytics.worker.testdata.EventJson;
import com.urlshortener.events.model.LinkEvent;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BatchProcessorTest {

    private FakeEventRepository repository;
    private RecordingDeadLetters deadLetters;
    private SimpleMeterRegistry registry;

    @BeforeEach
    void setUp() {
        repository = new FakeEventRepository();
        deadLetters = new RecordingDeadLetters();
        registry = new SimpleMeterRegistry();
    }

    @AfterEach
    void clearInterrupt() {
        Thread.interrupted();
    }

    @Test
    void validBatchIsWrittenAndCountedWithoutDeadLetters() {
        SourceRecord created = new SourceRecord("k1", EventJson.created(EventJson.newEventId(), "aB3xY"));
        SourceRecord redirected = new SourceRecord("k2", EventJson.redirected(EventJson.newEventId(), "aB3xY"));
        repository.respondWith(new WriteResult(2, 0));

        processor(2, 0).process(List.of(created, redirected));

        assertThat(repository.calls()).hasSize(1);
        assertThat(repository.calls().get(0)).extracting(LinkEvent::shortCode).containsExactly("aB3xY", "aB3xY");
        assertThat(deadLetters.letters()).isEmpty();
        assertThat(registry.counter("analytics.worker.inserted").count()).isEqualTo(2.0);
        assertThat(registry.counter("analytics.worker.conflicts").count()).isZero();
    }

    @Test
    void conflictsFromRepositoryAreCounted() {
        repository.respondWith(new WriteResult(1, 2));

        processor(0, 0).process(List.of(new SourceRecord("k", EventJson.notFound(EventJson.newEventId(), "zZ9yY"))));

        assertThat(registry.counter("analytics.worker.inserted").count()).isEqualTo(1.0);
        assertThat(registry.counter("analytics.worker.conflicts").count()).isEqualTo(2.0);
    }

    @Test
    void invalidRecordIsDeadLetteredWithParserReasonAndSourcePreserved() {
        SourceRecord poison = new SourceRecord("bad-key", "not json");
        SourceRecord good = new SourceRecord("good-key", EventJson.notFound(EventJson.newEventId(), "zZ9yY"));

        processor(1, 0).process(List.of(poison, good));

        assertThat(deadLetters.letters()).hasSize(1);
        DeadLetter letter = deadLetters.letters().get(0);
        assertThat(letter.source()).isEqualTo(poison);
        assertThat(letter.reason()).isEqualTo(DeadLetter.Reason.INVALID_EVENT);
        assertThat(letter.detail()).startsWith("malformed JSON");
        assertThat(repository.calls().get(0)).extracting(LinkEvent::shortCode).containsExactly("zZ9yY");
        assertThat(registry.counter("analytics.dlq", "reason", "invalid_event").count()).isEqualTo(1.0);
    }

    @Test
    void nullPayloadIsDeadLetteredAsEmpty() {
        processor(0, 0).process(List.of(new SourceRecord("k", null)));

        assertThat(deadLetters.letters()).singleElement()
                .satisfies(letter -> assertThat(letter.detail()).isEqualTo("payload is empty"));
        assertThat(repository.calls()).isEmpty();
    }

    @Test
    void batchWithOnlyInvalidRecordsSkipsDatabase() {
        processor(0, 0).process(List.of(new SourceRecord("k", "{}")));

        assertThat(repository.calls()).isEmpty();
        assertThat(deadLetters.letters()).hasSize(1);
        assertThat(registry.counter("analytics.worker.inserted").count()).isZero();
    }

    @Test
    void emptyBatchDoesNothing() {
        processor(0, 0).process(List.of());

        assertThat(repository.calls()).isEmpty();
        assertThat(deadLetters.letters()).isEmpty();
    }

    @Test
    void transientWriteFailureIsRetriedUntilSuccess() {
        repository.failNext(2);
        repository.respondWith(new WriteResult(1, 0));

        processor(3, 0).process(List.of(validCreated()));

        assertThat(repository.calls()).hasSize(3);
        assertThat(deadLetters.letters()).isEmpty();
        assertThat(registry.counter("analytics.worker.inserted").count()).isEqualTo(1.0);
    }

    @Test
    void persistentWriteFailureDeadLettersEveryValidRecord() {
        repository.failAlways();
        SourceRecord first = validCreated();
        SourceRecord second = new SourceRecord("k2", EventJson.redirected(EventJson.newEventId(), "aB3xY"));

        processor(2, 0).process(List.of(first, second));

        assertThat(repository.calls()).hasSize(3);
        assertThat(deadLetters.letters()).hasSize(2);
        assertThat(deadLetters.letters()).allSatisfy(letter -> {
            assertThat(letter.reason()).isEqualTo(DeadLetter.Reason.DB_UNAVAILABLE);
            assertThat(letter.detail()).isEqualTo("fake write failure");
        });
        assertThat(deadLetters.letters()).extracting(DeadLetter::source).containsExactly(first, second);
        assertThat(registry.counter("analytics.dlq", "reason", "db_unavailable").count()).isEqualTo(2.0);
        assertThat(registry.counter("analytics.worker.inserted").count()).isZero();
    }

    @Test
    void zeroRetriesMeansSingleAttemptBeforeDeadLetter() {
        repository.failAlways();

        processor(0, 0).process(List.of(validCreated()));

        assertThat(repository.calls()).hasSize(1);
        assertThat(deadLetters.letters()).singleElement()
                .satisfies(letter -> assertThat(letter.reason()).isEqualTo(DeadLetter.Reason.DB_UNAVAILABLE));
    }

    @Test
    void interruptDuringBackoffAbortsAndRestoresInterruptFlag() {
        repository.failAlways();
        Thread.currentThread().interrupt();
        BatchProcessor processor = processor(3, 1_000);

        assertThatThrownBy(() -> processor.process(List.of(validCreated())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("interrupted during analytics write retry backoff")
                .hasCauseInstanceOf(InterruptedException.class);
        assertThat(Thread.currentThread().isInterrupted()).isTrue();
        assertThat(deadLetters.letters()).isEmpty();
    }

    private static SourceRecord validCreated() {
        return new SourceRecord("k1", EventJson.created(EventJson.newEventId(), "aB3xY"));
    }

    private BatchProcessor processor(int maxDbRetries, long backoffMillis) {
        return new BatchProcessor(repository, deadLetters, new InstrumentationService(registry),
                maxDbRetries, backoffMillis);
    }
}
