-- Tenant-scoped, replay-safe audit of Meta WhatsApp delivery status webhooks.
-- Raw webhook bodies and recipient phone numbers are deliberately not persisted.
ALTER TABLE whatsapp_messages
    ADD COLUMN provider_delivery_status VARCHAR(16),
    ADD COLUMN provider_delivery_status_at TIMESTAMPTZ,
    ADD CONSTRAINT chk_whatsapp_provider_delivery_status
        CHECK (
            (provider_delivery_status IS NULL AND provider_delivery_status_at IS NULL)
            OR (
                provider_delivery_status IS NOT NULL
                AND provider_delivery_status IN ('SENT','DELIVERED','READ','FAILED')
                AND provider_delivery_status_at IS NOT NULL
            )
        );

CREATE INDEX idx_whatsapp_messages_tenant_delivery_status
    ON whatsapp_messages(tenant_id, provider_delivery_status, provider_delivery_status_at DESC)
    WHERE provider_delivery_status IS NOT NULL;

CREATE TABLE whatsapp_webhook_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    event_key VARCHAR(64) NOT NULL CHECK (event_key ~ '^[0-9a-f]{64}$'),
    event_type VARCHAR(32) NOT NULL CHECK (event_type = 'MESSAGE_STATUS'),
    provider_message_id VARCHAR(128) NOT NULL,
    provider_status VARCHAR(16) NOT NULL
        CHECK (provider_status IN ('SENT','DELIVERED','READ','FAILED')),
    provider_timestamp TIMESTAMPTZ NOT NULL,
    recipient_hash VARCHAR(64) NOT NULL CHECK (recipient_hash ~ '^[0-9a-f]{64}$'),
    provider_error_code VARCHAR(64),
    payload_digest VARCHAR(64) NOT NULL CHECK (payload_digest ~ '^[0-9a-f]{64}$'),
    processing_status VARCHAR(16) NOT NULL DEFAULT 'RECEIVED'
        CHECK (processing_status IN ('RECEIVED','PROCESSED','IGNORED')),
    processing_reason VARCHAR(64),
    attempt_count INTEGER NOT NULL DEFAULT 0 CHECK (attempt_count >= 0 AND attempt_count <= 10),
    last_attempt_at TIMESTAMPTZ,
    received_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processed_at TIMESTAMPTZ,
    CONSTRAINT uq_whatsapp_webhook_tenant_event UNIQUE (tenant_id,event_key),
    CONSTRAINT chk_whatsapp_webhook_processing_time CHECK (
        (processing_status='RECEIVED' AND processed_at IS NULL)
        OR (processing_status IN ('PROCESSED','IGNORED') AND processed_at IS NOT NULL)
    )
);

CREATE INDEX idx_whatsapp_webhook_tenant_message_time
    ON whatsapp_webhook_events(tenant_id,provider_message_id,provider_timestamp DESC);

CREATE INDEX idx_whatsapp_webhook_received
    ON whatsapp_webhook_events(received_at)
    WHERE processing_status='RECEIVED';

COMMENT ON TABLE whatsapp_webhook_events IS
    'Deduplicated Meta delivery-status events. Stores hashes and status metadata only; never stores raw payloads or phone numbers.';
COMMENT ON COLUMN whatsapp_webhook_events.attempt_count IS
    'Bounded retries for a provider callback that arrives before its outbound message ID is committed.';
