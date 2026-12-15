-- Persist automation event/action snapshots so failed runs can be safely retried.
-- Completed action records are committed atomically with each action's database side effects.
ALTER TABLE automation_runs ADD COLUMN event_payload JSONB;
ALTER TABLE automation_runs ADD COLUMN action_snapshot JSONB;
ALTER TABLE automation_runs ADD COLUMN next_attempt_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE automation_runs ADD COLUMN claimed_at TIMESTAMP;

CREATE TABLE automation_run_actions (
    run_id UUID NOT NULL REFERENCES automation_runs(id) ON DELETE CASCADE,
    action_order INT NOT NULL,
    action_type VARCHAR(100) NOT NULL,
    completed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (run_id, action_order)
);

CREATE INDEX idx_automation_retry_due ON automation_runs(status, next_attempt_at)
    WHERE status='RETRY_WAIT';
CREATE INDEX idx_automation_claim_lease ON automation_runs(status, claimed_at)
    WHERE status='RUNNING' AND event_payload IS NOT NULL;
