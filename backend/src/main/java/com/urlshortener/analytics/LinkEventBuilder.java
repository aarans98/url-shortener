package com.urlshortener.analytics;

import com.urlshortener.events.model.LinkCreatedEvent;
import com.urlshortener.events.model.LinkEventType;
import com.urlshortener.events.model.LinkNotFoundEvent;
import com.urlshortener.events.model.LinkRedirectedEvent;
import com.urlshortener.events.useragent.ParsedUserAgent;
import com.urlshortener.events.useragent.UserAgentParser;
import com.urlshortener.events.util.HostExtractor;
import com.urlshortener.events.util.UuidV7;
import com.urlshortener.events.util.VisitorHasher;

import java.time.Clock;
import java.time.LocalDate;

final class LinkEventBuilder {

    private static final int SCHEMA_VERSION = 1;

    private final Clock clock;
    private final VisitorHasher visitorHasher;

    LinkEventBuilder(Clock clock, VisitorHasher visitorHasher) {
        this.clock = clock;
        this.visitorHasher = visitorHasher;
    }

    LinkCreatedEvent created(String shortCode, String owner, String destinationUrl) {
        return new LinkCreatedEvent(
                SCHEMA_VERSION,
                newEventId(),
                LinkEventType.LINK_CREATED,
                occurredAt(),
                shortCode,
                owner,
                hostOf(destinationUrl)
        );
    }

    LinkRedirectedEvent redirected(String shortCode, String destinationUrl, String ip, String userAgent) {
        ParsedUserAgent parsed = UserAgentParser.parse(userAgent);
        return new LinkRedirectedEvent(
                SCHEMA_VERSION,
                newEventId(),
                LinkEventType.LINK_REDIRECTED,
                occurredAt(),
                shortCode,
                302,
                hostOf(destinationUrl),
                parsed.deviceType(),
                parsed.osType(),
                parsed.browser(),
                visitorHasher.hash(ip, userAgent, LocalDate.now(clock))
        );
    }

    LinkNotFoundEvent notFound(String shortCode) {
        return new LinkNotFoundEvent(
                SCHEMA_VERSION,
                newEventId(),
                LinkEventType.LINK_NOT_FOUND,
                occurredAt(),
                shortCode,
                404
        );
    }

    private String newEventId() {
        return UuidV7.generate(clock);
    }

    private String occurredAt() {
        return clock.instant().toString();
    }

    private static String hostOf(String destinationUrl) {
        return HostExtractor.hostOf(destinationUrl).orElseThrow(
                () -> new IllegalArgumentException("destination has no host"));
    }
}
