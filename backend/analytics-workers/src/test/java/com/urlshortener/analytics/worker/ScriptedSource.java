package com.urlshortener.analytics.worker;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

class ScriptedSource implements EventSource {

    private final Deque<List<SourceRecord>> batches = new ArrayDeque<>();
    private final Runnable whenDrained;
    private int commits;

    ScriptedSource(Runnable whenDrained, List<List<SourceRecord>> scripted) {
        this.whenDrained = whenDrained;
        this.batches.addAll(scripted);
    }

    @Override
    public List<SourceRecord> poll() {
        if (batches.isEmpty()) {
            whenDrained.run();
            return new ArrayList<>();
        }
        return batches.poll();
    }

    @Override
    public void commit() {
        commits++;
    }

    int commits() {
        return commits;
    }
}
