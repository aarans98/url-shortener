package com.urlshortener.analytics.worker;

import java.util.List;

public interface EventSource {

    List<SourceRecord> poll();

    void commit();
}
