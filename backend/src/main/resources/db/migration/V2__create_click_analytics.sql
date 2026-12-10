CREATE TABLE IF NOT EXISTS click_events (
    event_id VARCHAR(36) PRIMARY KEY,
    code VARCHAR(32) NOT NULL,
    clicked_at TIMESTAMPTZ NOT NULL,
    referrer_host VARCHAR(255)
);

CREATE INDEX IF NOT EXISTS ix_click_events_code_clicked_at
    ON click_events (code, clicked_at DESC);
