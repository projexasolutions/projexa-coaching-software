-- Add optional invoice linkage for queued finance reminders; existing rows remain untouched.
ALTER TABLE whatsapp_messages ADD COLUMN invoice_id UUID;
ALTER TABLE whatsapp_messages ADD COLUMN reminder_kind VARCHAR(20);
ALTER TABLE whatsapp_messages ADD COLUMN reminder_date DATE;
ALTER TABLE whatsapp_messages ADD COLUMN days_overdue INT;

ALTER TABLE whatsapp_messages ADD CONSTRAINT fk_whatsapp_message_invoice_tenant
    FOREIGN KEY (tenant_id,invoice_id) REFERENCES invoices(tenant_id,id);

ALTER TABLE whatsapp_messages ADD CONSTRAINT chk_whatsapp_invoice_reminder_metadata
CHECK (
    (invoice_id IS NULL AND reminder_kind IS NULL AND reminder_date IS NULL AND days_overdue IS NULL)
    OR
    (invoice_id IS NOT NULL AND reminder_kind IS NOT NULL AND reminder_date IS NOT NULL
        AND days_overdue IS NOT NULL AND reminder_kind IN ('DUE','OVERDUE')
        AND ((reminder_kind='DUE' AND days_overdue=0)
            OR (reminder_kind='OVERDUE' AND days_overdue IN (1,3,7))))
);

CREATE INDEX idx_whatsapp_messages_invoice
    ON whatsapp_messages(tenant_id,invoice_id)
    WHERE invoice_id IS NOT NULL;
