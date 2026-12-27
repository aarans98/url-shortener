package com.urlshortener.analytics.worker.deadletter;

import java.util.ArrayList;
import java.util.List;

public final class RecordingDeadLetters implements DeadLetterSink {

    private final List<DeadLetter> letters = new ArrayList<>();

    @Override
    public void publish(List<DeadLetter> batch) {
        letters.addAll(batch);
    }

    public List<DeadLetter> letters() {
        return letters;
    }
}
