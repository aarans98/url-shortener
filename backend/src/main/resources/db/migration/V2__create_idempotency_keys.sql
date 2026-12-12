CREATE TABLE url_generation_idempotency (
    principal       VARCHAR(128)  NOT NULL,
    idempotency_key VARCHAR(128)  NOT NULL,
    request_hash    VARCHAR(64)   NOT NULL,
    short_code      VARCHAR(6)    NOT NULL,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    CONSTRAINT pk_url_generation_idempotency PRIMARY KEY (principal, idempotency_key)
);

CREATE INDEX idx_url_generation_idempotency_short_code ON url_generation_idempotency (short_code);
