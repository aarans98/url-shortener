-- Core table for the URL shortener.
-- The short code is stored separately from the public host so that the public
-- base URL can change without rewriting every row.
CREATE TABLE urls (
    id          BIGSERIAL    PRIMARY KEY,
    short_code  VARCHAR(6)   NOT NULL,
    actual_url  VARCHAR(1024) NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    expires_at  TIMESTAMPTZ  NOT NULL,
    CONSTRAINT chk_urls_short_code
        CHECK (short_code ~ '^[0-9A-Za-z]{4,6}$'),
    CONSTRAINT chk_urls_actual_url
        CHECK (actual_url ~* '^https?://'),
    CONSTRAINT chk_urls_expiry
        CHECK (expires_at > created_at)
);

-- The unique index is both the uniqueness guarantee and the primary lookup
-- path for redirects.
CREATE UNIQUE INDEX idx_urls_short_code ON urls (short_code);

-- Supports the batched retention/cleanup job.
CREATE INDEX idx_urls_expires_at ON urls (expires_at);

COMMENT ON TABLE urls IS 'Short links with a one-month default lifetime';
COMMENT ON COLUMN urls.short_code IS 'Random Base62 identifier; 6 chars by default';
COMMENT ON COLUMN urls.actual_url IS 'Validated absolute http(s) destination URL';
