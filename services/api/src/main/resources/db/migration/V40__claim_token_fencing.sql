-- Fence automation and outbox state transitions to the current claim owner.
ALTER TABLE automation_runs ADD COLUMN claim_token UUID;
ALTER TABLE outbox_events ADD COLUMN claim_token UUID;
