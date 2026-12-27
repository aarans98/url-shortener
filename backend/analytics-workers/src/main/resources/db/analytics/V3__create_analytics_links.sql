CREATE TABLE analytics_links (
    short_code        TEXT         PRIMARY KEY,
    owner             TEXT         NOT NULL,
    destination_host  TEXT         NOT NULL,
    created_at        TIMESTAMPTZ  NOT NULL
);
