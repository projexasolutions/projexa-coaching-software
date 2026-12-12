-- V61: route Meta phone-level throughput callbacks by the provider-verified display number.
-- Duplicate or malformed existing mappings abort the migration; no settings rows are rewritten or deleted.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM tenant_whatsapp_settings
        WHERE business_account_id IS NOT NULL
          AND verified_phone_number IS NOT NULL
        GROUP BY business_account_id,
                 regexp_replace(verified_phone_number, '[^0-9]', '', 'g')
        HAVING COUNT(*) > 1
            OR regexp_replace(verified_phone_number, '[^0-9]', '', 'g') !~ '^[0-9]{7,15}$'
    ) THEN
        RAISE EXCEPTION
            'Duplicate or invalid verified WhatsApp display-number mappings exist; reconcile tenant ownership before applying V61';
    END IF;
END $$;

CREATE UNIQUE INDEX uq_tenant_whatsapp_waba_verified_phone
    ON tenant_whatsapp_settings(
        business_account_id,
        (regexp_replace(verified_phone_number, '[^0-9]', '', 'g'))
    )
    WHERE business_account_id IS NOT NULL
      AND verified_phone_number IS NOT NULL;

COMMENT ON INDEX uq_tenant_whatsapp_waba_verified_phone IS
    'A provider-verified display phone number maps to at most one tenant within a WABA after normalization.';

CREATE TABLE whatsapp_phone_signal_webhook_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    event_key VARCHAR(64) NOT NULL CHECK (event_key ~ '^[0-9a-f]{64}$'),
    phone_fingerprint VARCHAR(64) NOT NULL CHECK (phone_fingerprint ~ '^[0-9a-f]{64}$'),
    event_type VARCHAR(32) NOT NULL CHECK (event_type IN ('ONBOARDING','THROUGHPUT_UPGRADE')),
    limit_tier VARCHAR(32) NOT NULL CHECK (limit_tier IN (
        'TIER_50','TIER_250','TIER_2K','TIER_10K','TIER_100K','TIER_NOT_SET','TIER_UNLIMITED')),
    provider_timestamp TIMESTAMPTZ NOT NULL,
    payload_digest VARCHAR(64) NOT NULL CHECK (payload_digest ~ '^[0-9a-f]{64}$'),
    processing_status VARCHAR(16) NOT NULL DEFAULT 'RECEIVED'
        CHECK (processing_status IN ('RECEIVED','PROCESSED','IGNORED')),
    processing_reason VARCHAR(64),
    received_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processed_at TIMESTAMPTZ,
    CONSTRAINT uq_whatsapp_phone_signal_tenant_event UNIQUE (tenant_id,event_key),
    CONSTRAINT uq_whatsapp_phone_signal_provider_time
        UNIQUE (tenant_id,phone_fingerprint,provider_timestamp),
    CONSTRAINT chk_whatsapp_phone_signal_processing_time CHECK (
        (processing_status='RECEIVED' AND processed_at IS NULL)
        OR (processing_status IN ('PROCESSED','IGNORED') AND processed_at IS NOT NULL)
    )
);

CREATE INDEX idx_whatsapp_phone_signal_received
    ON whatsapp_phone_signal_webhook_events(received_at)
    WHERE processing_status='RECEIVED';
CREATE INDEX idx_whatsapp_phone_signal_tenant_phone_time
    ON whatsapp_phone_signal_webhook_events(tenant_id,phone_fingerprint,provider_timestamp DESC);

COMMENT ON TABLE whatsapp_phone_signal_webhook_events IS
    'Deduplicated Meta phone throughput signals. Stores a tenant-bound phone fingerprint only; raw display numbers and callback bodies are not persisted.';
COMMENT ON COLUMN whatsapp_phone_signal_webhook_events.limit_tier IS
    'Meta max_daily_conversations_per_business tier; operational metadata only, not template quality or an account restriction.';
