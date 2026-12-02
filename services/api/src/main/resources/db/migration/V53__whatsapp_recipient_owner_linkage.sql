-- Persist the owner of student/guardian-derived WhatsApp recipients and revalidate it at final send.
-- Existing queue rows are intentionally marked LEGACY_UNVERIFIED and must not be sent automatically.

CREATE UNIQUE INDEX IF NOT EXISTS uq_students_tenant_id_id ON students(tenant_id,id);
CREATE UNIQUE INDEX IF NOT EXISTS uq_parents_tenant_id_id ON parents(tenant_id,id);

ALTER TABLE student_parents ADD COLUMN tenant_id UUID;
UPDATE student_parents sp SET tenant_id=s.tenant_id
FROM students s WHERE s.id=sp.student_id AND sp.tenant_id IS NULL;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM student_parents sp
        JOIN students s ON s.id=sp.student_id
        JOIN parents p ON p.id=sp.parent_id
        WHERE sp.tenant_id IS DISTINCT FROM s.tenant_id
           OR s.tenant_id IS DISTINCT FROM p.tenant_id
    ) THEN
        RAISE EXCEPTION 'V53 blocked: student-parent relationships contain cross-tenant links; review them before retrying';
    END IF;
    IF EXISTS (
        SELECT 1 FROM student_parents WHERE is_primary=true
        GROUP BY tenant_id,student_id HAVING COUNT(*)>1
    ) THEN
        RAISE EXCEPTION 'V53 blocked: a student has multiple primary guardians; resolve duplicates before retrying';
    END IF;
END $$;

ALTER TABLE student_parents ALTER COLUMN tenant_id SET NOT NULL;
ALTER TABLE student_parents ADD CONSTRAINT fk_student_parents_tenant_student
    FOREIGN KEY (tenant_id,student_id) REFERENCES students(tenant_id,id);
ALTER TABLE student_parents ADD CONSTRAINT fk_student_parents_tenant_parent
    FOREIGN KEY (tenant_id,parent_id) REFERENCES parents(tenant_id,id);
CREATE UNIQUE INDEX uq_student_parents_one_primary
    ON student_parents(tenant_id,student_id) WHERE is_primary=true;
CREATE INDEX idx_student_parents_tenant_student ON student_parents(tenant_id,student_id);

ALTER TABLE whatsapp_messages ADD COLUMN recipient_owner_type VARCHAR(24) NOT NULL DEFAULT 'LEGACY_UNVERIFIED';
ALTER TABLE whatsapp_messages ADD COLUMN recipient_student_id UUID;
ALTER TABLE whatsapp_messages ADD COLUMN recipient_parent_id UUID;
ALTER TABLE whatsapp_messages ADD CONSTRAINT chk_whatsapp_message_recipient_owner CHECK (
    (recipient_owner_type IN ('LEGACY_UNVERIFIED','PAYLOAD_PATH')
        AND recipient_student_id IS NULL AND recipient_parent_id IS NULL)
    OR (recipient_owner_type='STUDENT'
        AND recipient_student_id IS NOT NULL AND recipient_parent_id IS NULL)
    OR (recipient_owner_type='PRIMARY_GUARDIAN'
        AND recipient_student_id IS NOT NULL AND recipient_parent_id IS NOT NULL)
);
ALTER TABLE whatsapp_messages ADD CONSTRAINT fk_whatsapp_message_recipient_student
    FOREIGN KEY (tenant_id,recipient_student_id) REFERENCES students(tenant_id,id);
ALTER TABLE whatsapp_messages ADD CONSTRAINT fk_whatsapp_message_recipient_parent
    FOREIGN KEY (tenant_id,recipient_parent_id) REFERENCES parents(tenant_id,id);
CREATE INDEX idx_whatsapp_message_recipient_owner
    ON whatsapp_messages(tenant_id,recipient_owner_type,recipient_student_id,recipient_parent_id);
