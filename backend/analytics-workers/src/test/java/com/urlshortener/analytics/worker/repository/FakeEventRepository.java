package com.urlshortener.analytics.worker.repository;

import com.urlshortener.events.model.LinkEvent;

import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

public class FakeEventRepository implements EventRepository {

    private final Deque<Boolean> outcomes = new ArrayDeque<>();
    private final List<List<LinkEvent>> calls = new ArrayList<>();
    private WriteResult result;
    private boolean failAlways;

    public void failNext(int times) {
        for (int i = 0; i < times; i++) {
            outcomes.add(false);
        }
    }

    public void failAlways() {
        failAlways = true;
    }

    public void respondWith(WriteResult writeResult) {
        this.result = writeResult;
    }

    public List<List<LinkEvent>> calls() {
        return calls;
    }

    @Override
    public WriteResult insertBatch(List<LinkEvent> events) {
        calls.add(List.copyOf(events));
        boolean fail = failAlways || (!outcomes.isEmpty() && !outcomes.poll());
        if (fail) {
            throw new AnalyticsWriteException("fake write failure", new SQLException("boom"));
        }
        return result != null ? result : new WriteResult(events.size(), 0);
    }
}
