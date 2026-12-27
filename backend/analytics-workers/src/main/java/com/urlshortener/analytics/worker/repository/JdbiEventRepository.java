package com.urlshortener.analytics.worker.repository;

import com.urlshortener.analytics.db.AnalyticsDataSourceFactory;
import com.urlshortener.analytics.worker.repository.mapper.EventColumnMapper;
import com.urlshortener.analytics.worker.repository.mapper.EventColumns;
import com.urlshortener.analytics.worker.repository.mapper.LinkColumns;
import com.urlshortener.events.model.LinkEvent;
import org.jdbi.v3.core.Jdbi;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.List;

public final class JdbiEventRepository implements EventRepository {

    private final Jdbi jdbi;

    public JdbiEventRepository(DataSource dataSource) {
        this.jdbi = AnalyticsDataSourceFactory.createJdbi(dataSource);
    }

    @Override
    public WriteResult insertBatch(List<LinkEvent> events) {
        if (events.isEmpty()) {
            return new WriteResult(0, 0);
        }
        try {
            return jdbi.inTransaction(handle -> write(handle.attach(EventDBInterface.class), events));
        } catch (Exception exception) {
            throw new AnalyticsWriteException("analytics batch write failed", rootSqlCause(exception));
        }
    }

    private static WriteResult write(EventDBInterface dao, List<LinkEvent> events) {
        EventColumns eventColumns = EventColumnMapper.toEventColumns(events);
        int[] outcomes = dao.insertEvents(
                eventColumns.eventDates(), eventColumns.eventIds(), eventColumns.schemaVersions(),
                eventColumns.eventTypes(), eventColumns.occurredAts(), eventColumns.shortCodes(),
                eventColumns.owners(), eventColumns.destinationHosts(), eventColumns.statusCodes(),
                eventColumns.deviceTypes(), eventColumns.osTypes(), eventColumns.browsers(),
                eventColumns.visitorHashes());

        LinkColumns linkColumns = EventColumnMapper.toLinkColumns(events);
        if (!linkColumns.shortCodes().isEmpty()) {
            dao.upsertLinks(linkColumns.shortCodes(), linkColumns.owners(),
                    linkColumns.destinationHosts(), linkColumns.createdAts());
        }

        return toWriteResult(outcomes);
    }

    private static WriteResult toWriteResult(int[] outcomes) {
        int inserted = 0;
        int conflicts = 0;
        for (int outcome : outcomes) {
            if (outcome == 0) {
                conflicts++;
            } else {
                inserted++;
            }
        }
        return new WriteResult(inserted, conflicts);
    }

    private static Throwable rootSqlCause(Throwable throwable) {
        for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException) {
                return cause;
            }
        }
        return throwable;
    }
}
