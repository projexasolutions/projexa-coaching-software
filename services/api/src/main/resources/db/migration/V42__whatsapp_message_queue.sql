CREATE TABLE whatsapp_messages (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    recipient_e164 VARCHAR(16) NOT NULL CHECK (recipient_e164 ~ '^\\+[1-9][0-9]{7,14}$'),
    template_name VARCHAR(128) NOT NULL CHECK (template_name ~ '^[a-z0-9_]{1,128}$'),
    template_language VARCHAR(32) NOT NULL CHECK (template_language ~ '^[a-z]{2,3}([_-][A-Za-z]{2,8})?$'),
    parameters JSONB NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(parameters) = 'object'),
    idempotency_key VARCHAR(128) NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'PENDING_POLICY'
        CHECK (status IN ('PENDING_POLICY','QUEUED','PROCESSING','RETRY_WAIT','SENT','FAILED','CANCELLED','DEAD_LETTER')),
    attempt_count INTEGER NOT NULL DEFAULT 0 CHECK (attempt_count >= 0 AND attempt_count <= 5),
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    claimed_at TIMESTAMPTZ,
    claim_token UUID,
    provider_message_id VARCHAR(128),
    last_error VARCHAR(255),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_whatsapp_messages_tenant_idempotency UNIQUE (tenant_id, idempotency_key)
);

CREATE INDEX idx_whatsapp_messages_due
    ON whatsapp_messages(status, next_attempt_at, created_at)
    WHERE status IN ('QUEUED','RETRY_WAIT');

CREATE INDEX idx_whatsapp_messages_claims
    ON whatsapp_messages(status, claimed_at)
    WHERE status = 'PROCESSING';
