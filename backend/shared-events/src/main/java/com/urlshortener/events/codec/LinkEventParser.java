package com.urlshortener.events.codec;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.urlshortener.events.model.LinkCreatedEvent;
import com.urlshortener.events.model.LinkEvent;
import com.urlshortener.events.model.LinkEventType;
import com.urlshortener.events.model.LinkNotFoundEvent;
import com.urlshortener.events.model.LinkRedirectedEvent;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class LinkEventParser {

    private static final int MAX_PAYLOAD_BYTES = 1024;
    private static final int SCHEMA_VERSION = 1;

    private static final Set<String> COMMON_FIELDS =
            Set.of("schema_version", "event_id", "event_type", "occurred_at", "short_code");
    private static final Map<LinkEventType, Set<String>> ALLOWED_FIELDS = Map.of(
            LinkEventType.LINK_CREATED, withCommonFields("owner", "destination_host"),
            LinkEventType.LINK_REDIRECTED, withCommonFields(
                    "status_code", "destination_host", "device_type", "os_type", "browser", "visitor_hash"),
            LinkEventType.LINK_NOT_FOUND, withCommonFields("status_code"));

    private LinkEventParser() {
    }

    public static LinkEvent parse(String json) {
        requirePayloadSize(json);
        JsonObject object = parseObject(json);
        LinkEventType type = readEventType(object);
        requireAllowedFields(object, ALLOWED_FIELDS.get(type));
        requireSchemaVersion(object);
        LinkEvent event = deserialize(object, type);
        LinkEventValidator.validate(event);
        return event;
    }

    private static void requirePayloadSize(String json) {
        if (json.getBytes(StandardCharsets.UTF_8).length >= MAX_PAYLOAD_BYTES) {
            throw new InvalidLinkEventException("payload must be under 1 KB");
        }
    }

    private static JsonObject parseObject(String json) {
        try {
            JsonElement element = JsonParser.parseString(json);
            if (!element.isJsonObject()) {
                throw new InvalidLinkEventException("payload must be a JSON object");
            }
            return element.getAsJsonObject();
        } catch (JsonParseException e) {
            throw new InvalidLinkEventException("malformed JSON: " + e.getMessage());
        }
    }

    private static LinkEventType readEventType(JsonObject object) {
        LinkEventType type = eventTypeOrNull(object.get("event_type"));
        if (type == null) {
            throw new InvalidLinkEventException("missing or invalid field: event_type");
        }
        return type;
    }

    private static LinkEventType eventTypeOrNull(JsonElement element) {
        try {
            return LinkEventCodec.GSON.fromJson(element, LinkEventType.class);
        } catch (JsonParseException e) {
            return null;
        }
    }

    private static void requireAllowedFields(JsonObject object, Set<String> allowed) {
        for (String key : object.keySet()) {
            if (!allowed.contains(key)) {
                throw new InvalidLinkEventException("unknown field: " + key);
            }
        }
    }

    private static void requireSchemaVersion(JsonObject object) {
        JsonElement version = object.get("schema_version");
        if (version == null || !version.isJsonPrimitive() || !version.getAsJsonPrimitive().isNumber()) {
            throw new InvalidLinkEventException("missing or invalid field: schema_version");
        }
        if (version.getAsNumber().doubleValue() != SCHEMA_VERSION) {
            throw new InvalidLinkEventException("unsupported schema_version: " + version.getAsString());
        }
    }

    private static LinkEvent deserialize(JsonObject object, LinkEventType type) {
        try {
            return switch (type) {
                case LINK_CREATED -> LinkEventCodec.GSON.fromJson(object, LinkCreatedEvent.class);
                case LINK_REDIRECTED -> LinkEventCodec.GSON.fromJson(object, LinkRedirectedEvent.class);
                case LINK_NOT_FOUND -> LinkEventCodec.GSON.fromJson(object, LinkNotFoundEvent.class);
            };
        } catch (JsonParseException e) {
            throw new InvalidLinkEventException("invalid field value: " + e.getMessage());
        }
    }

    private static Set<String> withCommonFields(String... fields) {
        List<String> all = new ArrayList<>(COMMON_FIELDS);
        all.addAll(List.of(fields));
        return Set.copyOf(all);
    }
}
