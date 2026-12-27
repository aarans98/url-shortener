package com.urlshortener.events.codec;

import com.google.gson.JsonParser;
import com.urlshortener.events.model.DeviceType;
import com.urlshortener.events.model.LinkCreatedEvent;
import com.urlshortener.events.model.LinkEventType;
import com.urlshortener.events.model.LinkNotFoundEvent;
import com.urlshortener.events.model.LinkRedirectedEvent;
import com.urlshortener.events.model.OsType;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class LinkEventCodecTest {

    static final String CREATED_JSON = """
            {
              "schema_version": 1,
              "event_id": "0190f3a2-8d2e-7e5c-8b3f-6f9d2c1e5b78",
              "event_type": "link_created",
              "occurred_at": "2026-12-27T10:14:02.441Z",
              "short_code": "aB3xY",
              "owner": "alice",
              "destination_host": "example.com"
            }""";

    static final String REDIRECTED_JSON = """
            {
              "schema_version": 1,
              "event_id": "0190f3a2-7c1e-7d4b-9a2f-5e8c1b0d4a67",
              "event_type": "link_redirected",
              "occurred_at": "2026-12-27T10:15:30.123Z",
              "short_code": "aB3xY",
              "status_code": 302,
              "destination_host": "example.com",
              "device_type": "mobile",
              "os_type": "android",
              "browser": "chrome",
              "visitor_hash": "3f5a9c1e0b7d2f4a6c8e1b3d5f7a9c0e2b4d6f8a1c3e5b7d9f0a2c4e6b8d1f3a"
            }""";

    static final String NOT_FOUND_JSON = """
            {
              "schema_version": 1,
              "event_id": "0190f3a2-9a10-7f00-8c11-2d3e4f5a6b7c",
              "event_type": "link_not_found",
              "occurred_at": "2026-12-27T10:16:00.000Z",
              "short_code": "zZ9yY",
              "status_code": 404
            }""";

    @Test
    void toJson_writesCreatedEventAsDocumentedJson() {
        LinkCreatedEvent event = new LinkCreatedEvent(1,
                "0190f3a2-8d2e-7e5c-8b3f-6f9d2c1e5b78", LinkEventType.LINK_CREATED,
                "2026-12-27T10:14:02.441Z", "aB3xY", "alice", "example.com");

        assertThat(JsonParser.parseString(LinkEventCodec.toJson(event)))
                .isEqualTo(JsonParser.parseString(CREATED_JSON));
    }

    @Test
    void toJson_writesRedirectedEventAsDocumentedJson() {
        LinkRedirectedEvent event = new LinkRedirectedEvent(1,
                "0190f3a2-7c1e-7d4b-9a2f-5e8c1b0d4a67", LinkEventType.LINK_REDIRECTED,
                "2026-12-27T10:15:30.123Z", "aB3xY", 302, "example.com",
                DeviceType.MOBILE, OsType.ANDROID, "chrome",
                "3f5a9c1e0b7d2f4a6c8e1b3d5f7a9c0e2b4d6f8a1c3e5b7d9f0a2c4e6b8d1f3a");

        assertThat(JsonParser.parseString(LinkEventCodec.toJson(event)))
                .isEqualTo(JsonParser.parseString(REDIRECTED_JSON));
    }

    @Test
    void toJson_writesNotFoundEventAsDocumentedJson() {
        LinkNotFoundEvent event = new LinkNotFoundEvent(1,
                "0190f3a2-9a10-7f00-8c11-2d3e4f5a6b7c", LinkEventType.LINK_NOT_FOUND,
                "2026-12-27T10:16:00.000Z", "zZ9yY", 404);

        assertThat(JsonParser.parseString(LinkEventCodec.toJson(event)))
                .isEqualTo(JsonParser.parseString(NOT_FOUND_JSON));
    }

    @Test
    void toJson_keepsEveryEventUnderOneKilobyte() {
        LinkRedirectedEvent event = new LinkRedirectedEvent(1,
                "0190f3a2-7c1e-7d4b-9a2f-5e8c1b0d4a67", LinkEventType.LINK_REDIRECTED,
                "2026-12-27T10:15:30.123Z", "aB3xY", 302, "example.com",
                DeviceType.MOBILE, OsType.ANDROID, "chrome",
                "3f5a9c1e0b7d2f4a6c8e1b3d5f7a9c0e2b4d6f8a1c3e5b7d9f0a2c4e6b8d1f3a");

        assertThat(LinkEventCodec.toJson(event).getBytes(StandardCharsets.UTF_8).length).isLessThan(1024);
    }
}
