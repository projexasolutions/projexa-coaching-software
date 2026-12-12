-- Lease metadata enables recovery of publisher claims after process interruption.
ALTER TABLE outbox_events ADD COLUMN claimed_at TIMESTAMP;
ALTER TABLE outbox_events ADD COLUMN last_error TEXT;
ALTER TABLE outbox_events ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP;

CREATE INDEX idx_outbox_stale_claims ON outbox_events(status, claimed_at);
