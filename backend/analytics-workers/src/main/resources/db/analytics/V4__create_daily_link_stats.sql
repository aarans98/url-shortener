CREATE TABLE daily_link_stats (
    stat_date        DATE         NOT NULL,
    short_code       TEXT         NOT NULL,
    clicks           BIGINT       NOT NULL DEFAULT 0,
    unique_visitors  BIGINT       NOT NULL DEFAULT 0,
    last_clicked_at  TIMESTAMPTZ,
    PRIMARY KEY (stat_date, short_code)
);
