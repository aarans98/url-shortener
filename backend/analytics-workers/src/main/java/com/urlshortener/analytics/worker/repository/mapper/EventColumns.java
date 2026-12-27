package com.urlshortener.analytics.worker.repository.mapper;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record EventColumns(
        List<LocalDate> eventDates,
        List<UUID> eventIds,
        List<Integer> schemaVersions,
        List<String> eventTypes,
        List<OffsetDateTime> occurredAts,
        List<String> shortCodes,
        List<String> owners,
        List<String> destinationHosts,
        List<Integer> statusCodes,
        List<String> deviceTypes,
        List<String> osTypes,
        List<String> browsers,
        List<String> visitorHashes
) {
}
