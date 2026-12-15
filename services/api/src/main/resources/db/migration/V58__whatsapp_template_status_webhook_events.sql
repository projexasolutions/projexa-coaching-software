-- Persist monotonic provider template-status observations and deduplicated callback metadata.
-- No raw webhook payloads, rejection prose, or recipient data are stored.
ALTER TABLE whatsapp_templates
    ADD COLUMN provider_status_event_at TIMESTAMPTZ,
    ADD COLUMN provider_status_event_key VARCHAR(64)
        CHECK (provider_status_event_key IS NULL OR provider_status_event_key ~ '^[0-9a-f]{64}$');

CREATE INDEX idx_whatsapp_templates_tenant_provider_id
    ON whatsapp_templates(tenant_id,provider_template_id)
    WHERE provider_template_id IS NOT NULL;

CREATE TABLE whatsapp_template_webhook_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    event_key VARCHAR(64) NOT NULL CHECK (event_key ~ '^[0-9a-f]{64}$'),
    provider_template_id VARCHAR(32) NOT NULL CHECK (provider_template_id ~ '^[0-9]{1,32}$'),
    template_name VARCHAR(128) NOT NULL CHECK (template_name ~ '^[a-z0-9_]{1,128}$'),
    template_language VARCHAR(32) NOT NULL CHECK (template_language ~ '^[a-z]{2,3}([_-][A-Za-z]{2,8})?$'),
    provider_event VARCHAR(32) NOT NULL CHECK (provider_event ~ '^[A-Z][A-Z0-9_]{0,31}$'),
    mapped_status VARCHAR(20) NOT NULL CHECK (mapped_status IN ('APPROVED','REJECTED','PAUSED')),
    provider_timestamp TIMESTAMPTZ NOT NULL,
    reason_code VARCHAR(64) CHECK (reason_code IS NULL OR reason_code ~ '^[A-Z0-9_]{1,64}$'),
    payload_digest VARCHAR(64) NOT NULL CHECK (payload_digest ~ '^[0-9a-f]{64}$'),
    processing_status VARCHAR(16) NOT NULL DEFAULT 'RECEIVED'
        CHECK (processing_status IN ('RECEIVED','PROCESSED','IGNORED')),
    processing_reason VARCHAR(64),
    received_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processed_at TIMESTAMPTZ,
    CONSTRAINT uq_whatsapp_template_webhook_tenant_event UNIQUE (tenant_id,event_key),
    CONSTRAINT uq_whatsapp_template_webhook_tenant_template_time
        UNIQUE (tenant_id,provider_template_id,provider_timestamp),
    CONSTRAINT chk_whatsapp_template_webhook_processing_time CHECK (
        (processing_status='RECEIVED' AND processed_at IS NULL)
        OR (processing_status IN ('PROCESSED','IGNORED') AND processed_at IS NOT NULL)
    )
);

CREATE INDEX idx_whatsapp_template_webhook_received
    ON whatsapp_template_webhook_events(received_at)
    WHERE processing_status='RECEIVED';
CREATE INDEX idx_whatsapp_template_webhook_tenant_template_time
    ON whatsapp_template_webhook_events(tenant_id,provider_template_id,provider_timestamp DESC);

COMMENT ON TABLE whatsapp_template_webhook_events IS
    'Deduplicated Meta template lifecycle callbacks. Stores normalized metadata only, never raw webhook payloads or rejection prose.';
COMMENT ON COLUMN whatsapp_templates.provider_status_event_at IS
    'Latest provider-originated template status timestamp observed from a Graph API snapshot or signed status webhook.';
