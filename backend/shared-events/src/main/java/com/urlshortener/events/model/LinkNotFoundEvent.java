package com.urlshortener.events.model;

import com.google.gson.annotations.SerializedName;

public record LinkNotFoundEvent(
        @SerializedName("schema_version") int schemaVersion,
        @SerializedName("event_id") String eventId,
        @SerializedName("event_type") LinkEventType eventType,
        @SerializedName("occurred_at") String occurredAt,
        @SerializedName("short_code") String shortCode,
        @SerializedName("status_code") int statusCode
) implements LinkEvent {
}
