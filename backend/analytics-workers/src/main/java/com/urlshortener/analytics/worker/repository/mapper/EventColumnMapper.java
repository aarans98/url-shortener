package com.urlshortener.analytics.worker.repository.mapper;

import com.urlshortener.events.model.LinkCreatedEvent;
import com.urlshortener.events.model.LinkEvent;
import com.urlshortener.events.model.LinkNotFoundEvent;
import com.urlshortener.events.model.LinkRedirectedEvent;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class EventColumnMapper {

    private EventColumnMapper() {
    }

    public static EventColumns toEventColumns(List<LinkEvent> events) {
        List<LocalDate> eventDates = new ArrayList<>();
        List<UUID> eventIds = new ArrayList<>();
        List<Integer> schemaVersions = new ArrayList<>();
        List<String> eventTypes = new ArrayList<>();
        List<OffsetDateTime> occurredAts = new ArrayList<>();
        List<String> shortCodes = new ArrayList<>();
        List<String> owners = new ArrayList<>();
        List<String> destinationHosts = new ArrayList<>();
        List<Integer> statusCodes = new ArrayList<>();
        List<String> deviceTypes = new ArrayList<>();
        List<String> osTypes = new ArrayList<>();
        List<String> browsers = new ArrayList<>();
        List<String> visitorHashes = new ArrayList<>();

        for (LinkEvent event : events) {
            Instant occurredAt = Instant.parse(event.occurredAt());
            EventTypeColumns typeColumns = EventTypeColumns.of(event);

            eventDates.add(occurredAt.atZone(ZoneOffset.UTC).toLocalDate());
            eventIds.add(UUID.fromString(event.eventId()));
            schemaVersions.add(event.schemaVersion());
            eventTypes.add(wireName(event.eventType()));
            occurredAts.add(OffsetDateTime.ofInstant(occurredAt, ZoneOffset.UTC));
            shortCodes.add(event.shortCode());
            owners.add(typeColumns.owner());
            destinationHosts.add(typeColumns.destinationHost());
            statusCodes.add(typeColumns.statusCode());
            deviceTypes.add(typeColumns.deviceType());
            osTypes.add(typeColumns.osType());
            browsers.add(typeColumns.browser());
            visitorHashes.add(typeColumns.visitorHash());
        }

        return new EventColumns(eventDates, eventIds, schemaVersions, eventTypes, occurredAts, shortCodes,
                owners, destinationHosts, statusCodes, deviceTypes, osTypes, browsers, visitorHashes);
    }

    public static LinkColumns toLinkColumns(List<LinkEvent> events) {
        List<String> shortCodes = new ArrayList<>();
        List<String> owners = new ArrayList<>();
        List<String> destinationHosts = new ArrayList<>();
        List<OffsetDateTime> createdAts = new ArrayList<>();

        for (LinkEvent event : events) {
            if (event instanceof LinkCreatedEvent created) {
                shortCodes.add(created.shortCode());
                owners.add(created.owner());
                destinationHosts.add(created.destinationHost());
                createdAts.add(OffsetDateTime.ofInstant(Instant.parse(created.occurredAt()), ZoneOffset.UTC));
            }
        }

        return new LinkColumns(shortCodes, owners, destinationHosts, createdAts);
    }

    private static String wireName(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    private record EventTypeColumns(
            String owner,
            String destinationHost,
            Integer statusCode,
            String deviceType,
            String osType,
            String browser,
            String visitorHash
    ) {

        static EventTypeColumns of(LinkEvent event) {
            return switch (event) {
                case LinkCreatedEvent created -> new EventTypeColumns(
                        created.owner(), created.destinationHost(), null, null, null, null, null);
                case LinkRedirectedEvent redirected -> new EventTypeColumns(
                        null, redirected.destinationHost(), redirected.statusCode(),
                        wireName(redirected.deviceType()), wireName(redirected.osType()),
                        redirected.browser(), redirected.visitorHash());
                case LinkNotFoundEvent notFound -> new EventTypeColumns(
                        null, null, notFound.statusCode(), null, null, null, null);
            };
        }
    }
}
