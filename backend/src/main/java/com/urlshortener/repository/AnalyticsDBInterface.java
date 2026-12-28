package com.urlshortener.repository;

import com.urlshortener.model.DailyClicks;
import com.urlshortener.model.DimensionClicks;
import com.urlshortener.model.HeatmapCell;
import com.urlshortener.model.LinkClicks;
import com.urlshortener.repository.mapper.DailyClicksMapper;
import com.urlshortener.repository.mapper.DimensionClicksMapper;
import com.urlshortener.repository.mapper.HeatmapCellMapper;
import com.urlshortener.repository.mapper.LinkClicksMapper;
import org.jdbi.v3.sqlobject.config.RegisterRowMapper;
import org.jdbi.v3.sqlobject.customizer.Bind;
import org.jdbi.v3.sqlobject.statement.SqlQuery;

import java.time.LocalDate;
import java.util.List;

public interface AnalyticsDBInterface {

    String LINK_CLICKS = """
            FROM daily_link_stats s
            JOIN analytics_links l ON l.short_code = s.short_code
            WHERE s.stat_date BETWEEN :from AND :to
              AND (CAST(:shortCode AS VARCHAR) IS NULL OR s.short_code = CAST(:shortCode AS VARCHAR))
            GROUP BY s.short_code
            HAVING SUM(s.clicks) > 0
            """;

    @SqlQuery("""
            SELECT CAST(COALESCE(SUM(s.clicks), 0) AS BIGINT)
            FROM daily_link_stats s
            JOIN analytics_links l ON l.short_code = s.short_code
            WHERE s.stat_date BETWEEN :from AND :to
            """)
    long sumClicks(@Bind("from") LocalDate from, @Bind("to") LocalDate to);

    @SqlQuery("""
            SELECT COUNT(*)
            FROM analytics_links l
            WHERE CAST(l.created_at AT TIME ZONE 'UTC' AS DATE) BETWEEN :from AND :to
            """)
    long countLinksCreated(@Bind("from") LocalDate from, @Bind("to") LocalDate to);

    @SqlQuery("""
            SELECT COUNT(DISTINCT s.short_code)
            FROM daily_link_stats s
            JOIN analytics_links l ON l.short_code = s.short_code
            WHERE s.stat_date BETWEEN :from AND :to AND s.clicks > 0
            """)
    long countActiveLinks(@Bind("from") LocalDate from, @Bind("to") LocalDate to);

    @SqlQuery("""
            SELECT s.stat_date,
                   CAST(SUM(s.clicks) AS BIGINT) AS clicks
            FROM daily_link_stats s
            JOIN analytics_links l ON l.short_code = s.short_code
            WHERE s.stat_date BETWEEN :from AND :to
            GROUP BY s.stat_date
            ORDER BY s.stat_date
            """)
    @RegisterRowMapper(DailyClicksMapper.class)
    List<DailyClicks> dailyClicks(@Bind("from") LocalDate from, @Bind("to") LocalDate to);

    @SqlQuery("""
            SELECT EXISTS (
                SELECT 1 FROM analytics_links WHERE short_code = :shortCode
            )
            """)
    boolean exists(@Bind("shortCode") String shortCode);

    @SqlQuery("""
            SELECT COUNT(*)
            FROM (SELECT s.short_code
            """ + LINK_CLICKS + """
            ) AS linked
            """)
    long countLinks(
            @Bind("from") LocalDate from,
            @Bind("to") LocalDate to,
            @Bind("shortCode") String shortCode
    );

    @SqlQuery("""
            SELECT s.short_code,
                   CAST(SUM(s.clicks) AS BIGINT) AS clicks,
                   MAX(s.last_clicked_at) AS last_clicked_at
            """ + LINK_CLICKS + """
            ORDER BY clicks DESC, s.short_code ASC
            LIMIT :size OFFSET :offset
            """)
    @RegisterRowMapper(LinkClicksMapper.class)
    List<LinkClicks> linkPage(
            @Bind("from") LocalDate from,
            @Bind("to") LocalDate to,
            @Bind("shortCode") String shortCode,
            @Bind("size") int size,
            @Bind("offset") long offset
    );

    @SqlQuery("""
            SELECT d.value, CAST(SUM(d.clicks) AS BIGINT) AS clicks
            FROM daily_dim_stats d
            JOIN analytics_links l ON l.short_code = d.short_code
            WHERE d.dim = :dim
              AND d.stat_date BETWEEN :from AND :to
            GROUP BY d.value
            ORDER BY clicks DESC, d.value ASC
            """)
    @RegisterRowMapper(DimensionClicksMapper.class)
    List<DimensionClicks> breakdown(
            @Bind("dim") String dim,
            @Bind("from") LocalDate from,
            @Bind("to") LocalDate to
    );

    @SqlQuery("""
            SELECT CAST(EXTRACT(DOW FROM e.occurred_at AT TIME ZONE 'UTC') AS INTEGER) AS days_of_week,
                   CAST(EXTRACT(HOUR FROM e.occurred_at AT TIME ZONE 'UTC') AS INTEGER) AS hour,
                   COUNT(*) AS clicks
            FROM analytics_events e
            JOIN analytics_links l ON l.short_code = e.short_code
            WHERE e.event_type = 'link_redirected'
              AND e.event_date BETWEEN :from AND :to
            GROUP BY 1, 2
            """)
    @RegisterRowMapper(HeatmapCellMapper.class)
    List<HeatmapCell> heatmap(@Bind("from") LocalDate from, @Bind("to") LocalDate to);
}
