package com.urlshortener.analytics.worker.repository;

import org.jdbi.v3.sqlobject.customizer.Bind;
import org.jdbi.v3.sqlobject.statement.SqlBatch;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public interface EventDBInterface {

    @SqlBatch("""
            INSERT INTO analytics_events (event_date, event_id, schema_version, event_type, occurred_at, short_code,
                                          owner, destination_host, status_code, device_type, os_type, browser, visitor_hash)
            VALUES (:eventDate, :eventId, :schemaVersion, :eventType, :occurredAt, :shortCode, :owner, :destinationHost,
                    :statusCode, :deviceType, :osType, :browser, :visitorHash)
            ON CONFLICT (event_date, event_id) DO NOTHING
            """)
    int[] insertEvents(
            @Bind("eventDate") List<LocalDate> eventDates,
            @Bind("eventId") List<UUID> eventIds,
            @Bind("schemaVersion") List<Integer> schemaVersions,
            @Bind("eventType") List<String> eventTypes,
            @Bind("occurredAt") List<OffsetDateTime> occurredAts,
            @Bind("shortCode") List<String> shortCodes,
            @Bind("owner") List<String> owners,
            @Bind("destinationHost") List<String> destinationHosts,
            @Bind("statusCode") List<Integer> statusCodes,
            @Bind("deviceType") List<String> deviceTypes,
            @Bind("osType") List<String> osTypes,
            @Bind("browser") List<String> browsers,
            @Bind("visitorHash") List<String> visitorHashes
    );

    @SqlBatch("""
            INSERT INTO analytics_links (short_code, owner, destination_host, created_at)
            VALUES (:shortCode, :owner, :destinationHost, :createdAt)
            ON CONFLICT (short_code) DO NOTHING
            """)
    void upsertLinks(
            @Bind("shortCode") List<String> shortCodes,
            @Bind("owner") List<String> owners,
            @Bind("destinationHost") List<String> destinationHosts,
            @Bind("createdAt") List<OffsetDateTime> createdAts
    );
}
