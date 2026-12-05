-- Persist homework assignment context on queued WhatsApp messages and enforce tenant-safe linkage.
-- Existing messages remain unlinked; no historical message is assigned to a guessed homework record.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM assignments a
        LEFT JOIN batches b ON b.id=a.batch_id
        WHERE b.id IS NULL OR a.tenant_id IS DISTINCT FROM b.tenant_id
    ) THEN
        RAISE EXCEPTION 'V54 blocked: assignments contain missing or cross-tenant batch references; review them before retrying';
    END IF;
END $$;
ALTER TABLE batches ADD CONSTRAINT uq_batches_tenant_id UNIQUE (tenant_id,id);
ALTER TABLE assignments
    ADD CONSTRAINT fk_assignments_tenant_batch FOREIGN KEY (tenant_id,batch_id) REFERENCES batches(tenant_id,id),
    ADD CONSTRAINT uq_assignments_tenant_id_batch UNIQUE (tenant_id,id,batch_id);
ALTER TABLE whatsapp_messages
    ADD COLUMN assignment_id UUID,
    ADD COLUMN assignment_batch_id UUID,
    ADD COLUMN assignment_due_at TIMESTAMP;
ALTER TABLE whatsapp_messages
    ADD CONSTRAINT fk_whatsapp_message_homework_assignment
        FOREIGN KEY (tenant_id,assignment_id,assignment_batch_id)
        REFERENCES assignments(tenant_id,id,batch_id)
        ON DELETE SET NULL (assignment_id,assignment_batch_id),
    ADD CONSTRAINT chk_whatsapp_homework_assignment_metadata
        CHECK ((assignment_id IS NULL AND assignment_batch_id IS NULL)
            OR (assignment_id IS NOT NULL AND assignment_batch_id IS NOT NULL)),
    ADD CONSTRAINT chk_whatsapp_homework_assignment_owner
        CHECK (assignment_id IS NULL OR (
            invoice_id IS NULL AND recipient_owner_type IN ('STUDENT','PRIMARY_GUARDIAN')
            AND recipient_student_id IS NOT NULL
        ));
CREATE INDEX idx_whatsapp_messages_homework_assignment
    ON whatsapp_messages(tenant_id,assignment_id) WHERE assignment_id IS NOT NULL;

-- A batch move invalidates the queued assignment snapshot. ON UPDATE SET NULL with a
-- column list is not supported by PostgreSQL, so clear the optional linkage in a trigger.
CREATE OR REPLACE FUNCTION clear_whatsapp_assignment_linkage_on_batch_change()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.batch_id IS DISTINCT FROM OLD.batch_id THEN
        UPDATE whatsapp_messages
        SET assignment_id=NULL, assignment_batch_id=NULL
        WHERE tenant_id=OLD.tenant_id
          AND assignment_id=OLD.id
          AND assignment_batch_id=OLD.batch_id;
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_assignments_clear_whatsapp_linkage_after_batch_change
BEFORE UPDATE OF batch_id ON assignments
FOR EACH ROW
EXECUTE FUNCTION clear_whatsapp_assignment_linkage_on_batch_change();
