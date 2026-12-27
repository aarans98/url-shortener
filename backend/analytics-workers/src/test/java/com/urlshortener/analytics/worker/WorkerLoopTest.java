package com.urlshortener.analytics.worker;

import com.urlshortener.analytics.worker.deadletter.RecordingDeadLetters;
import com.urlshortener.analytics.worker.instrumentation.InstrumentationService;
import com.urlshortener.analytics.worker.repository.FakeEventRepository;
import com.urlshortener.analytics.worker.repository.WriteResult;
import com.urlshortener.analytics.worker.testdata.EventJson;
import com.urlshortener.events.model.LinkEvent;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WorkerLoopTest {

    @Test
    void writesBatchBeforeCommittingOffsets() {
        List<String> order = new ArrayList<>();
        FakeEventRepository repository = new FakeEventRepository() {
            @Override
            public WriteResult insertBatch(List<LinkEvent> events) {
                order.add("write");
                return super.insertBatch(events);
            }
        };
        SourceRecord record = new SourceRecord("k", EventJson.notFound(EventJson.newEventId(), "zZ9yY"));
        WorkerLoop[] loopRef = new WorkerLoop[1];
        ScriptedSource source = new ScriptedSource(() -> loopRef[0].stop(), List.of(List.of(record))) {
            @Override
            public void commit() {
                order.add("commit");
                super.commit();
            }
        };
        loopRef[0] = new WorkerLoop(source, processor(repository, new RecordingDeadLetters()));

        loopRef[0].run();

        assertThat(order).containsExactly("write", "commit");
        assertThat(source.commits()).isEqualTo(1);
    }

    @Test
    void emptyPollNeitherProcessesNorCommits() {
        FakeEventRepository repository = new FakeEventRepository();
        WorkerLoop[] loopRef = new WorkerLoop[1];
        ScriptedSource source = new ScriptedSource(() -> loopRef[0].stop(), List.of(List.of()));
        loopRef[0] = new WorkerLoop(source, processor(repository, new RecordingDeadLetters()));

        loopRef[0].run();

        assertThat(repository.calls()).isEmpty();
        assertThat(source.commits()).isZero();
    }

    @Test
    void keepsPollingUntilStopped() {
        FakeEventRepository repository = new FakeEventRepository();
        SourceRecord first = new SourceRecord("a", EventJson.notFound(EventJson.newEventId(), "aaaaa"));
        SourceRecord second = new SourceRecord("b", EventJson.notFound(EventJson.newEventId(), "bbbbb"));
        WorkerLoop[] loopRef = new WorkerLoop[1];
        ScriptedSource source = new ScriptedSource(() -> loopRef[0].stop(),
                List.of(List.of(first), List.of(), List.of(second)));
        loopRef[0] = new WorkerLoop(source, processor(repository, new RecordingDeadLetters()));

        loopRef[0].run();

        assertThat(repository.calls()).hasSize(2);
        assertThat(source.commits()).isEqualTo(2);
    }

    private static BatchProcessor processor(FakeEventRepository repository, RecordingDeadLetters deadLetters) {
        return new BatchProcessor(repository, deadLetters,
                new InstrumentationService(new SimpleMeterRegistry()), 0, 0);
    }
}
