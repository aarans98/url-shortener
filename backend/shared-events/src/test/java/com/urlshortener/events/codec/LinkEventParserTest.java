package com.urlshortener.events.codec;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.urlshortener.events.model.LinkCreatedEvent;
import com.urlshortener.events.model.LinkEvent;
import com.urlshortener.events.model.LinkRedirectedEvent;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LinkEventParserTest {

    @Nested
    class RoundTrip {

        @Test
        void parse_returnsCreatedEventThatSerializesBackUnchanged() {
            LinkEvent event = LinkEventParser.parse(LinkEventCodecTest.CREATED_JSON);

            assertThat(event).isInstanceOf(LinkCreatedEvent.class);
            assertThat(JsonParser.parseString(LinkEventCodec.toJson(event)))
                    .isEqualTo(JsonParser.parseString(LinkEventCodecTest.CREATED_JSON));
        }

        @Test
        void parse_returnsRedirectedEventThatSerializesBackUnchanged() {
            LinkEvent event = LinkEventParser.parse(LinkEventCodecTest.REDIRECTED_JSON);

            assertThat(event).isInstanceOf(LinkRedirectedEvent.class);
            assertThat(JsonParser.parseString(LinkEventCodec.toJson(event)))
                    .isEqualTo(JsonParser.parseString(LinkEventCodecTest.REDIRECTED_JSON));
        }

        @Test
        void parse_returnsNotFoundEventThatSerializesBackUnchanged() {
            LinkEvent event = LinkEventParser.parse(LinkEventCodecTest.NOT_FOUND_JSON);

            assertThat(JsonParser.parseString(LinkEventCodec.toJson(event)))
                    .isEqualTo(JsonParser.parseString(LinkEventCodecTest.NOT_FOUND_JSON));
        }
    }

    @Nested
    class Rejections {

        @Test
        void parse_rejectsUnknownSchemaVersion() {
            assertRejected(replace(LinkEventCodecTest.CREATED_JSON, "\"schema_version\": 1", "\"schema_version\": 2"),
                    "unsupported schema_version: 2");
        }

        @Test
        void parse_rejectsMissingSchemaVersion() {
            assertRejected(without(LinkEventCodecTest.CREATED_JSON, "schema_version"),
                    "missing or invalid field: schema_version");
        }

        @Test
        void parse_rejectsMissingRequiredField() {
            assertRejected(without(LinkEventCodecTest.CREATED_JSON, "destination_host"),
                    "missing or invalid field: destination_host");
        }

        @Test
        void parse_rejectsMissingEventId() {
            assertRejected(without(LinkEventCodecTest.CREATED_JSON, "event_id"),
                    "missing or invalid field: event_id");
        }

        @Test
        void parse_rejectsUnknownEventType() {
            assertRejected(replace(LinkEventCodecTest.CREATED_JSON, "link_created", "link_deleted"),
                    "missing or invalid field: event_type");
        }

        @Test
        void parse_rejectsEventTypeThatIsNotAString() {
            assertRejected(replace(LinkEventCodecTest.CREATED_JSON, "\"link_created\"",
                    "{\"kind\": \"link_created\"}"),
                    "missing or invalid field: event_type");
        }

        @Test
        void parse_rejectsIpField() {
            assertRejected(withField(LinkEventCodecTest.REDIRECTED_JSON, "ip", "\"203.0.113.7\""),
                    "unknown field: ip");
        }

        @Test
        void parse_rejectsUserAgentField() {
            assertRejected(withField(LinkEventCodecTest.REDIRECTED_JSON, "user_agent", "\"Mozilla/5.0\""),
                    "unknown field: user_agent");
        }

        @Test
        void parse_rejectsQueryField() {
            assertRejected(withField(LinkEventCodecTest.REDIRECTED_JSON, "query", "\"utm=1\""),
                    "unknown field: query");
        }

        @Test
        void parse_rejectsDeviceFieldOnLinkCreated() {
            assertRejected(withField(LinkEventCodecTest.CREATED_JSON, "device_type", "\"mobile\""),
                    "unknown field: device_type");
        }

        @Test
        void parse_rejectsPayloadOverOneKilobyte() {
            String longOwner = "a".repeat(1024);
            assertRejected(replace(LinkEventCodecTest.CREATED_JSON, "\"alice\"", "\"" + longOwner + "\""),
                    "payload must be under 1 KB");
        }

        @Test
        void parse_rejectsMalformedJson() {
            assertRejected("{not json", "malformed JSON");
        }

        @Test
        void parse_rejectsNonObjectPayload() {
            assertRejected("[1, 2]", "payload must be a JSON object");
        }

        @Test
        void parse_rejectsEventIdThatIsNotUuidV7() {
            assertRejected(replace(LinkEventCodecTest.CREATED_JSON,
                    "0190f3a2-8d2e-7e5c-8b3f-6f9d2c1e5b78", "0190f3a2-8d2e-4e5c-8b3f-6f9d2c1e5b78"),
                    "event_id must be UUIDv7");
        }

        @Test
        void parse_rejectsOccurredAtThatIsNotIsoInstant() {
            assertRejected(replace(LinkEventCodecTest.CREATED_JSON,
                    "2026-12-27T10:14:02.441Z", "27/12/2026 10:14"),
                    "occurred_at must be ISO-8601 UTC");
        }

        @Test
        void parse_rejectsDestinationHostWithPath() {
            assertRejected(replace(LinkEventCodecTest.CREATED_JSON, "example.com", "example.com/path"),
                    "destination_host must be host only");
        }

        @Test
        void parse_rejectsUnknownDeviceType() {
            assertRejected(replace(LinkEventCodecTest.REDIRECTED_JSON, "\"mobile\"", "\"watch\""),
                    "missing or invalid field: device_type");
        }

        @Test
        void parse_rejectsShortVisitorHash() {
            assertRejected(replace(LinkEventCodecTest.REDIRECTED_JSON, "3f5a9c1e0b7d2f4a6c8e1b3d5f7a9c0e2b4d6f8a1c3e5b7d9f0a2c4e6b8d1f3a", "abc"),
                    "visitor_hash must be 64 lowercase hex chars");
        }

        @Test
        void parse_rejectsRedirectWithWrongStatusCode() {
            assertRejected(replace(LinkEventCodecTest.REDIRECTED_JSON, "\"status_code\": 302", "\"status_code\": 301"),
                    "status_code must be 302");
        }

        @Test
        void parse_rejectsNotFoundWithWrongStatusCode() {
            assertRejected(replace(LinkEventCodecTest.NOT_FOUND_JSON, "\"status_code\": 404", "\"status_code\": 500"),
                    "status_code must be 404");
        }

        @Test
        void parse_rejectsSchemaVersionThatIsNotNumber() {
            assertRejected(replace(LinkEventCodecTest.CREATED_JSON, "\"schema_version\": 1", "\"schema_version\": \"1\""),
                    "missing or invalid field: schema_version");
        }

        @Test
        void parse_rejectsSchemaVersionThatIsNotPrimitive() {
            assertRejected(replace(LinkEventCodecTest.CREATED_JSON, "\"schema_version\": 1", "\"schema_version\": [1]"),
                    "missing or invalid field: schema_version");
        }

        @Test
        void parse_rejectsBlankRequiredText() {
            assertRejected(replace(LinkEventCodecTest.CREATED_JSON, "\"alice\"", "\"   \""),
                    "missing or invalid field: owner");
        }

        @Test
        void parse_rejectsFieldValueThatCannotBeDeserialized() {
            assertRejected(replace(LinkEventCodecTest.REDIRECTED_JSON, "\"status_code\": 302", "\"status_code\": \"abc\""),
                    "invalid field value");
        }

        private void assertRejected(String json, String reason) {
            assertThatThrownBy(() -> LinkEventParser.parse(json))
                    .isInstanceOf(InvalidLinkEventException.class)
                    .hasMessageContaining(reason);
        }

        private static String replace(String json, String from, String to) {
            assertThat(json).contains(from);
            return json.replace(from, to);
        }

        private static String without(String json, String key) {
            JsonObject object = JsonParser.parseString(json).getAsJsonObject();
            object.remove(key);
            return object.toString();
        }

        private static String withField(String json, String key, String rawValue) {
            JsonObject object = JsonParser.parseString(json).getAsJsonObject();
            object.add(key, JsonParser.parseString(rawValue));
            return object.toString();
        }
    }
}
