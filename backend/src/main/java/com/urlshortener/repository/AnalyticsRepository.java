package com.urlshortener.repository;

import com.urlshortener.exception.RepositoryException;
import com.urlshortener.instrumentation.InstrumentationService;
import com.urlshortener.model.DailyClicks;
import com.urlshortener.model.DateRange;
import com.urlshortener.model.DimensionClicks;
import com.urlshortener.model.HeatmapCell;
import com.urlshortener.model.LinkClicks;
import org.jdbi.v3.core.Jdbi;

import java.util.List;
import java.util.function.Function;

public final class AnalyticsRepository {

    private static final String SUM_CLICKS = "sum_clicks";
    private static final String COUNT_LINKS_CREATED = "count_links_created";
    private static final String COUNT_ACTIVE_LINKS = "count_active_links";
    private static final String DAILY_CLICKS = "daily_clicks";
    private static final String LINK_EXISTS = "link_exists";
    private static final String COUNT_LINKS = "count_links";
    private static final String LINK_PAGE = "link_page";
    private static final String BREAKDOWN = "breakdown";
    private static final String HEATMAP = "heatmap";

    private final Jdbi jdbi;
    private final InstrumentationService instrumentation;

    public AnalyticsRepository(Jdbi jdbi, InstrumentationService instrumentation) {
        this.jdbi = jdbi;
        this.instrumentation = instrumentation;
    }

    public long sumClicks(DateRange range) {
        return read(SUM_CLICKS,
                dao -> dao.sumClicks(range.from(), range.to()));
    }

    public long countLinksCreated(DateRange range) {
        return read(COUNT_LINKS_CREATED,
                dao -> dao.countLinksCreated(range.from(), range.to()));
    }

    public long countActiveLinks(DateRange range) {
        return read(COUNT_ACTIVE_LINKS,
                dao -> dao.countActiveLinks(range.from(), range.to()));
    }

    public List<DailyClicks> dailyClicks(DateRange range) {
        return read(DAILY_CLICKS,
                dao -> dao.dailyClicks(range.from(), range.to()));
    }

    public boolean exists(String shortCode) {
        return read(LINK_EXISTS,
                dao -> dao.exists(shortCode));
    }

    public long countLinks(DateRange range, String shortCode) {
        return read(COUNT_LINKS,
                dao -> dao.countLinks(range.from(), range.to(), shortCode));
    }

    public List<LinkClicks> linkPage(DateRange range, String shortCode, int size, long offset) {
        return read(LINK_PAGE,
                dao -> dao.linkPage(range.from(), range.to(), shortCode, size, offset));
    }

    public List<DimensionClicks> breakdown(String dim, DateRange range) {
        return read(BREAKDOWN,
                dao -> dao.breakdown(dim, range.from(), range.to()));
    }

    public List<HeatmapCell> heatmap(DateRange range) {
        return read(HEATMAP,
                dao -> dao.heatmap(range.from(), range.to()));
    }

    private <T> T read(String operation, Function<AnalyticsDBInterface, T> query) {
        try {
            return query.apply(jdbi.onDemand(AnalyticsDBInterface.class));
        } catch (Exception exception) {
            instrumentation.dbFailure(operation, exception);
            throw new RepositoryException("Failed to read analytics " + operation, exception);
        }
    }
}
