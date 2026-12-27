package com.urlshortener.analytics.worker.testdata;

import com.urlshortener.events.util.UuidV7;

import java.time.Clock;

public final class EventJson {

    public static final String OCCURRED_AT = "2026-12-27T10:14:02.441Z";
    public static final String VISITOR_HASH = "3f5a9c1e0b7d2f4a6c8e1b3d5f7a9c0e2b4d6f8a1c3e5b7d9f0a2c4e6b8d1f3a";

    private EventJson() {
    }

    public static String newEventId() {
        return UuidV7.generate(Clock.systemUTC());
    }

    public static String created(String eventId, String shortCode) {
        return created(eventId, shortCode, "alice");
    }

    public static String created(String eventId, String shortCode, String owner) {
        return """
                {"schema_version": 1, "event_id": "%s", "event_type": "link_created", "occurred_at": "%s", \
                "short_code": "%s", "owner": "%s", "destination_host": "example.com"}\
                """.formatted(eventId, OCCURRED_AT, shortCode, owner);
    }

    public static String redirected(String eventId, String shortCode) {
        return """
                {"schema_version": 1, "event_id": "%s", "event_type": "link_redirected", "occurred_at": "%s", \
                "short_code": "%s", "status_code": 302, "destination_host": "example.com", \
                "device_type": "mobile", "os_type": "android", "browser": "chrome", "visitor_hash": "%s"}\
                """.formatted(eventId, OCCURRED_AT, shortCode, VISITOR_HASH);
    }

    public static String notFound(String eventId, String shortCode) {
        return """
                {"schema_version": 1, "event_id": "%s", "event_type": "link_not_found", "occurred_at": "%s", \
                "short_code": "%s", "status_code": 404}\
                """.formatted(eventId, OCCURRED_AT, shortCode);
    }
}
