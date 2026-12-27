CREATE TABLE daily_business_stats (
    stat_date       DATE    PRIMARY KEY,
    redirects       BIGINT  NOT NULL DEFAULT 0,
    not_found_hits  BIGINT  NOT NULL DEFAULT 0,
    links_created   BIGINT  NOT NULL DEFAULT 0
);
