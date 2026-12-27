package com.urlshortener.events.model;

import com.google.gson.annotations.SerializedName;

public record LinkCreatedEvent(
        @SerializedName("schema_version") int schemaVersion,
        @SerializedName("event_id") String eventId,
        @SerializedName("event_type") LinkEventType eventType,
        @SerializedName("occurred_at") String occurredAt,
        @SerializedName("short_code") String shortCode,
        @SerializedName("owner") String owner,
        @SerializedName("destination_host") String destinationHost
) implements LinkEvent {
}
