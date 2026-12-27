package com.urlshortener.analytics.worker;

import java.util.List;

public final class WorkerLoop {

    private final EventSource source;
    private final BatchProcessor processor;
    private volatile boolean running = true;

    public WorkerLoop(EventSource source, BatchProcessor processor) {
        this.source = source;
        this.processor = processor;
    }

    public void run() {
        while (running) {
            List<SourceRecord> batch = source.poll();
            if (!batch.isEmpty()) {
                processor.process(batch);
                source.commit();
            }
        }
    }

    public void stop() {
        running = false;
    }
}
