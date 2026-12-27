package com.urlshortener.events.model;

import com.google.gson.annotations.SerializedName;

public record LinkRedirectedEvent(
        @SerializedName("schema_version") int schemaVersion,
        @SerializedName("event_id") String eventId,
        @SerializedName("event_type") LinkEventType eventType,
        @SerializedName("occurred_at") String occurredAt,
        @SerializedName("short_code") String shortCode,
        @SerializedName("status_code") int statusCode,
        @SerializedName("destination_host") String destinationHost,
        @SerializedName("device_type") DeviceType deviceType,
        @SerializedName("os_type") OsType osType,
        @SerializedName("browser") String browser,
        @SerializedName("visitor_hash") String visitorHash
) implements LinkEvent {
}
