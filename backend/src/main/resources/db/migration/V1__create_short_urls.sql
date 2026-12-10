CREATE SEQUENCE IF NOT EXISTS short_urls_id_seq START WITH 1 INCREMENT BY 1;

CREATE TABLE IF NOT EXISTS short_urls (
    id BIGINT PRIMARY KEY,
    code VARCHAR(32) NOT NULL,
    original_url VARCHAR(2048) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_short_urls_code ON short_urls (code);
CREATE INDEX IF NOT EXISTS ix_short_urls_created_at_id
    ON short_urls (created_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS ix_short_urls_expires_at
    ON short_urls (expires_at)
    WHERE expires_at IS NOT NULL;
