-- Add an atomic tenant-scoped minute-window counter and claim-token reservation ledger.
-- These tables contain operational throttle metadata only, not message payloads or recipient PII.
CREATE TABLE whatsapp_dispatch_rate_limits (
    tenant_id UUID PRIMARY KEY REFERENCES tenants(id) ON DELETE CASCADE,
    window_started_at TIMESTAMPTZ NOT NULL,
    reserved_count INTEGER NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_whatsapp_dispatch_rate_count CHECK (reserved_count >= 0)
);

CREATE TABLE whatsapp_dispatch_rate_limit_reservations (
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    claim_token UUID NOT NULL,
    window_started_at TIMESTAMPTZ NOT NULL,
    reserved_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id,claim_token)
);

CREATE INDEX idx_whatsapp_rate_reservations_reserved_at
    ON whatsapp_dispatch_rate_limit_reservations(reserved_at);
