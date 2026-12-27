package com.urlshortener.analytics.worker.repository;

import com.urlshortener.events.model.LinkEvent;

import java.util.List;

public interface EventRepository {

    WriteResult insertBatch(List<LinkEvent> events);
}
