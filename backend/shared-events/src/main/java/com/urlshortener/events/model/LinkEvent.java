package com.urlshortener.events.model;

public sealed interface LinkEvent permits LinkCreatedEvent, LinkRedirectedEvent, LinkNotFoundEvent {

    int schemaVersion();

    String eventId();

    LinkEventType eventType();

    String occurredAt();

    String shortCode();
}
