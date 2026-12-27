CREATE EXTENSION IF NOT EXISTS timescaledb;

-- One row per link event. event_date is the UTC date of occurred_at and is the
-- hypertable partition key, so the primary key must include it.
CREATE TABLE analytics_events (
    event_date        DATE         NOT NULL,
    event_id          UUID         NOT NULL,
    schema_version    INTEGER      NOT NULL,
    event_type        TEXT         NOT NULL,
    occurred_at       TIMESTAMPTZ  NOT NULL,
    short_code        TEXT         NOT NULL,
    owner             TEXT,
    destination_host  TEXT,
    status_code       INTEGER,
    device_type       TEXT,
    os_type           TEXT,
    browser           TEXT,
    visitor_hash      TEXT,
    ingested_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    PRIMARY KEY (event_date, event_id),
    CONSTRAINT chk_analytics_events_type
        CHECK (event_type IN ('link_created', 'link_redirected', 'link_not_found'))
);
