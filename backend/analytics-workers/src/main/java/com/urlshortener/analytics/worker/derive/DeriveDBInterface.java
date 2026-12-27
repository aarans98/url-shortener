package com.urlshortener.analytics.worker.derive;

import org.jdbi.v3.sqlobject.customizer.Bind;
import org.jdbi.v3.sqlobject.statement.SqlQuery;
import org.jdbi.v3.sqlobject.statement.SqlUpdate;

import java.time.LocalDate;

public interface DeriveDBInterface {

    @SqlQuery("SELECT pg_try_advisory_lock(:key)")
    boolean tryLock(@Bind("key") long key);

    @SqlQuery("SELECT pg_advisory_unlock(:key)")
    boolean unlock(@Bind("key") long key);

    @SqlUpdate("DELETE FROM daily_link_stats WHERE stat_date = :statDate")
    void deleteLinkStats(@Bind("statDate") LocalDate statDate);

    @SqlUpdate("DELETE FROM daily_dim_stats WHERE stat_date = :statDate")
    void deleteDimStats(@Bind("statDate") LocalDate statDate);

    @SqlUpdate("DELETE FROM daily_business_stats WHERE stat_date = :statDate")
    void deleteBusinessStats(@Bind("statDate") LocalDate statDate);

    @SqlUpdate("""
            INSERT INTO daily_link_stats (stat_date, short_code, clicks, unique_visitors, last_clicked_at)
            SELECT event_date, short_code, count(*), count(DISTINCT visitor_hash), max(occurred_at)
            FROM analytics_events
            WHERE event_date = :statDate AND event_type = 'link_redirected'
            GROUP BY event_date, short_code
            """)
    void insertLinkStats(@Bind("statDate") LocalDate statDate);

    @SqlUpdate("""
            INSERT INTO daily_dim_stats (stat_date, short_code, dim, value, clicks)
            SELECT event_date, short_code, d.dim, d.val, count(*)
            FROM analytics_events
            CROSS JOIN LATERAL (VALUES ('device_type', device_type), ('os_type', os_type), ('browser', browser))
                AS d(dim, val)
            WHERE event_date = :statDate AND event_type = 'link_redirected' AND d.val IS NOT NULL
            GROUP BY event_date, short_code, d.dim, d.val
            """)
    void insertDimStats(@Bind("statDate") LocalDate statDate);

    @SqlUpdate("""
            INSERT INTO daily_business_stats (stat_date, redirects, not_found_hits, links_created)
            SELECT CAST(:statDate AS DATE),
                   count(*) FILTER (WHERE event_type = 'link_redirected'),
                   count(*) FILTER (WHERE event_type = 'link_not_found'),
                   count(*) FILTER (WHERE event_type = 'link_created')
            FROM analytics_events
            WHERE event_date = :statDate
            HAVING count(*) > 0
            """)
    void insertBusinessStats(@Bind("statDate") LocalDate statDate);
}
