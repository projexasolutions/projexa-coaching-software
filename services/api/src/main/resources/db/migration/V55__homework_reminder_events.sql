-- Durable, tenant-scoped idempotency ledger for homework due-soon reminder events.
-- assignment_id is an immutable source snapshot, intentionally not an FK: assignment deletion
-- must not erase the audit/idempotency evidence. Final-send validates the live assignment via V54.
CREATE TABLE homework_reminder_events (
    event_id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    assignment_id UUID NOT NULL,
    batch_id UUID NOT NULL,
    student_id UUID NOT NULL,
    reminder_offset_minutes INTEGER NOT NULL,
    assignment_due_at TIMESTAMP NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_homework_reminder_offset
        CHECK (reminder_offset_minutes BETWEEN 1 AND 10080),
    CONSTRAINT uq_homework_reminder_event_snapshot
        UNIQUE (tenant_id, assignment_id, batch_id, student_id,
                reminder_offset_minutes, assignment_due_at),
    CONSTRAINT fk_homework_reminder_tenant_batch
        FOREIGN KEY (tenant_id, batch_id) REFERENCES batches(tenant_id, id),
    CONSTRAINT fk_homework_reminder_tenant_student
        FOREIGN KEY (tenant_id, student_id) REFERENCES students(tenant_id, id)
);

CREATE INDEX idx_homework_reminder_events_tenant_created
    ON homework_reminder_events(tenant_id, created_at DESC);

COMMENT ON COLUMN homework_reminder_events.assignment_id IS
    'Immutable assignment identity snapshot; live lifecycle is revalidated by the V54 final-send boundary.';
COMMENT ON COLUMN homework_reminder_events.assignment_due_at IS
    'Tenant-local wall-clock due_at snapshot used in the reminder idempotency key.';
