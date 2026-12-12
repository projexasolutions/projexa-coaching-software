-- Tenant-scoped, idempotent reminder event ledger for invoice due/overdue events.
CREATE UNIQUE INDEX IF NOT EXISTS uq_invoices_tenant_id_id ON invoices(tenant_id,id);

CREATE TABLE finance_invoice_reminder_events (
    event_id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    invoice_id UUID NOT NULL,
    reminder_kind VARCHAR(20) NOT NULL,
    reminder_date DATE NOT NULL,
    days_overdue INT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_finance_invoice_reminder_invoice_tenant
        FOREIGN KEY (tenant_id,invoice_id) REFERENCES invoices(tenant_id,id),
    CONSTRAINT uq_finance_invoice_reminder
        UNIQUE (tenant_id,invoice_id,reminder_kind,reminder_date),
    CONSTRAINT chk_finance_invoice_reminder_kind
        CHECK ((reminder_kind='DUE' AND days_overdue=0)
            OR (reminder_kind='OVERDUE' AND days_overdue IN (1,3,7)))
);

CREATE INDEX idx_finance_invoice_reminder_date
    ON finance_invoice_reminder_events(tenant_id,reminder_date,reminder_kind);
