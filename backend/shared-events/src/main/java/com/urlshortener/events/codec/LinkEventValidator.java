package com.urlshortener.events.codec;

import com.urlshortener.events.model.LinkCreatedEvent;
import com.urlshortener.events.model.LinkEvent;
import com.urlshortener.events.model.LinkNotFoundEvent;
import com.urlshortener.events.model.LinkRedirectedEvent;
import com.urlshortener.events.util.HostExtractor;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;

final class LinkEventValidator {

    private static final int REDIRECT_STATUS = 302;
    private static final int NOT_FOUND_STATUS = 404;
    private static final Pattern UUID_V7 = Pattern.compile(
            "[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}", Pattern.CASE_INSENSITIVE);
    private static final Pattern VISITOR_HASH = Pattern.compile("[0-9a-f]{64}");

    private LinkEventValidator() {
    }

    static void validate(LinkEvent event) {
        validateCommon(event);
        switch (event) {
            case LinkCreatedEvent created -> validateCreated(created);
            case LinkRedirectedEvent redirected -> validateRedirected(redirected);
            case LinkNotFoundEvent notFound -> validateNotFound(notFound);
        }
    }

    private static void validateCommon(LinkEvent event) {
        requireText(event.eventId(), "event_id");
        if (!UUID_V7.matcher(event.eventId()).matches()) {
            throw invalid("event_id must be UUIDv7");
        }
        requireText(event.occurredAt(), "occurred_at");
        requireInstant(event.occurredAt());
        requireText(event.shortCode(), "short_code");
    }

    private static void validateCreated(LinkCreatedEvent event) {
        requireText(event.owner(), "owner");
        requireHost(event.destinationHost());
    }

    private static void validateRedirected(LinkRedirectedEvent event) {
        requireStatus(event.statusCode(), REDIRECT_STATUS);
        requireHost(event.destinationHost());
        requireNonNull(event.deviceType(), "device_type");
        requireNonNull(event.osType(), "os_type");
        requireText(event.browser(), "browser");
        requireVisitorHash(event.visitorHash());
    }

    private static void validateNotFound(LinkNotFoundEvent event) {
        requireStatus(event.statusCode(), NOT_FOUND_STATUS);
    }

    private static void requireInstant(String value) {
        try {
            Instant.parse(value);
        } catch (DateTimeParseException e) {
            throw invalid("occurred_at must be ISO-8601 UTC");
        }
    }

    private static void requireStatus(int actual, int expected) {
        if (actual != expected) {
            throw invalid("status_code must be " + expected);
        }
    }

    private static void requireHost(String host) {
        requireText(host, "destination_host");
        if (!HostExtractor.isHostOnly(host)) {
            throw invalid("destination_host must be host only");
        }
    }

    private static void requireVisitorHash(String hash) {
        requireText(hash, "visitor_hash");
        if (!VISITOR_HASH.matcher(hash).matches()) {
            throw invalid("visitor_hash must be 64 lowercase hex chars");
        }
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw invalid("missing or invalid field: " + field);
        }
    }

    private static void requireNonNull(Object value, String field) {
        if (value == null) {
            throw invalid("missing or invalid field: " + field);
        }
    }

    private static InvalidLinkEventException invalid(String reason) {
        return new InvalidLinkEventException(reason);
    }
}
