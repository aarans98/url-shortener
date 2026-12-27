CREATE TABLE daily_dim_stats (
    stat_date   DATE    NOT NULL,
    short_code  TEXT    NOT NULL,
    dim         TEXT    NOT NULL,
    value       TEXT    NOT NULL,
    clicks      BIGINT  NOT NULL DEFAULT 0,
    PRIMARY KEY (stat_date, short_code, dim, value),
    CONSTRAINT chk_daily_dim_stats_dim
        CHECK (dim IN ('device_type', 'os_type', 'browser'))
);
