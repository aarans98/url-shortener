-- Widen short_code to support user-provided custom codes.
-- Existing 4-6 char Base62 codes remain valid under the new rules.
ALTER TABLE urls DROP CONSTRAINT IF EXISTS chk_urls_short_code;
ALTER TABLE urls ALTER COLUMN short_code TYPE VARCHAR(64);

ALTER TABLE urls
    ADD CONSTRAINT chk_urls_short_code
        CHECK (short_code ~ '^[0-9A-Za-z][0-9A-Za-z_-]{3,63}$');

-- Idempotency table stores the generated/selected short code; widen to match.
ALTER TABLE url_generation_idempotency
    ALTER COLUMN short_code TYPE VARCHAR(64);
