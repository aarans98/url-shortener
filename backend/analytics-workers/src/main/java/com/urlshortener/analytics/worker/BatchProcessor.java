package com.urlshortener.analytics.worker;

import com.urlshortener.analytics.worker.deadletter.DeadLetter;
import com.urlshortener.analytics.worker.deadletter.DeadLetterSink;
import com.urlshortener.analytics.worker.instrumentation.InstrumentationService;
import com.urlshortener.analytics.worker.repository.AnalyticsWriteException;
import com.urlshortener.analytics.worker.repository.EventRepository;
import com.urlshortener.analytics.worker.repository.WriteResult;
import com.urlshortener.events.codec.InvalidLinkEventException;
import com.urlshortener.events.codec.LinkEventParser;
import com.urlshortener.events.model.LinkEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

public final class BatchProcessor {

    private static final Logger LOGGER = LoggerFactory.getLogger(BatchProcessor.class);

    private final EventRepository repository;
    private final DeadLetterSink deadLetters;
    private final InstrumentationService instrumentation;
    private final int maxDbRetries;
    private final long retryBackoffMillis;

    public BatchProcessor(
            EventRepository repository,
            DeadLetterSink deadLetters,
            InstrumentationService instrumentation,
            int maxDbRetries,
            long retryBackoffMillis
    ) {
        this.repository = repository;
        this.deadLetters = deadLetters;
        this.instrumentation = instrumentation;
        this.maxDbRetries = maxDbRetries;
        this.retryBackoffMillis = retryBackoffMillis;
    }

    public void process(List<SourceRecord> records) {
        List<ParsedRecord> valid = new ArrayList<>();
        List<DeadLetter> invalid = new ArrayList<>();
        for (SourceRecord record : records) {
            try {
                valid.add(new ParsedRecord(record, parse(record)));
            } catch (InvalidLinkEventException exception) {
                invalid.add(new DeadLetter(record, DeadLetter.Reason.INVALID_EVENT, exception.getMessage()));
            }
        }
        if (!invalid.isEmpty()) {
            deadLetter(invalid, DeadLetter.Reason.INVALID_EVENT);
        }
        if (!valid.isEmpty()) {
            writeValid(valid);
        }
    }

    private static LinkEvent parse(SourceRecord record) {
        if (record.value() == null) {
            throw new InvalidLinkEventException("payload is empty");
        }
        return LinkEventParser.parse(record.value());
    }

    private void writeValid(List<ParsedRecord> valid) {
        List<LinkEvent> events = valid.stream().map(ParsedRecord::event).toList();
        try {
            WriteResult result = insertWithRetry(events);
            instrumentation.inserted(result.inserted());
            instrumentation.conflicts(result.conflicts());
        } catch (AnalyticsWriteException exception) {
            LOGGER.error("analytics batch write failed after {} retries, routing {} events to DLQ",
                    maxDbRetries, valid.size(), exception);
            List<DeadLetter> letters = valid.stream()
                    .map(parsed -> new DeadLetter(parsed.source(), DeadLetter.Reason.DB_UNAVAILABLE, exception.getMessage()))
                    .toList();
            deadLetter(letters, DeadLetter.Reason.DB_UNAVAILABLE);
        }
    }

    private WriteResult insertWithRetry(List<LinkEvent> events) {
        for (int retry = 0; ; retry++) {
            try {
                return repository.insertBatch(events);
            } catch (AnalyticsWriteException exception) {
                LOGGER.warn("analytics batch write attempt {} failed", retry + 1, exception);
                if (retry == maxDbRetries) {
                    throw exception;
                }
                pause(retryBackoffMillis << retry);
            }
        }
    }

    private static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted during analytics write retry backoff", exception);
        }
    }

    private void deadLetter(List<DeadLetter> letters, DeadLetter.Reason reason) {
        deadLetters.publish(letters);
        instrumentation.deadLettered(reason, letters.size());
    }

    private record ParsedRecord(SourceRecord source, LinkEvent event) {
    }
}
