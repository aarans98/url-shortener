package com.urlshortener.analytics.worker.repository.mapper;

import java.time.OffsetDateTime;
import java.util.List;

public record LinkColumns(
        List<String> shortCodes,
        List<String> owners,
        List<String> destinationHosts,
        List<OffsetDateTime> createdAts
) {
}
