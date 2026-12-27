package com.urlshortener.analytics.worker.deadletter;

import java.util.List;

public interface DeadLetterSink {

    void publish(List<DeadLetter> letters);
}
