-- Store normalized Meta template quality/category signals with monotonic provider watermarks.
-- No raw callback payloads, recipient data, rejection prose, or alert descriptions are persisted.
ALTER TABLE whatsapp_templates
    ADD COLUMN provider_quality_score VARCHAR(16)
        CHECK (provider_quality_score IS NULL OR provider_quality_score IN ('GREEN','YELLOW','RED','UNKNOWN')),
    ADD COLUMN provider_quality_event_at TIMESTAMPTZ,
    ADD COLUMN provider_quality_event_key VARCHAR(64)
        CHECK (provider_quality_event_key IS NULL OR provider_quality_event_key ~ '^[0-9a-f]{64}$'),
    ADD COLUMN pending_category VARCHAR(24)
        CHECK (pending_category IS NULL OR pending_category IN ('UTILITY','MARKETING','AUTHENTICATION')),
    ADD COLUMN pending_category_at TIMESTAMPTZ,
    ADD COLUMN provider_category_event_at TIMESTAMPTZ,
    ADD COLUMN provider_category_event_key VARCHAR(64)
        CHECK (provider_category_event_key IS NULL OR provider_category_event_key ~ '^[0-9a-f]{64}$'),
    ADD COLUMN provider_category_sync_at TIMESTAMPTZ,
    ADD CONSTRAINT chk_whatsapp_template_pending_category_pair CHECK (
        (pending_category IS NULL AND pending_category_at IS NULL)
        OR (pending_category IS NOT NULL AND pending_category_at IS NOT NULL)
    );

CREATE INDEX idx_whatsapp_templates_tenant_quality
    ON whatsapp_templates(tenant_id,provider_quality_score)
    WHERE provider_quality_score IS NOT NULL;
CREATE INDEX idx_whatsapp_templates_tenant_pending_category
    ON whatsapp_templates(tenant_id,pending_category_at)
    WHERE pending_category IS NOT NULL;

CREATE TABLE whatsapp_template_signal_webhook_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    event_key VARCHAR(64) NOT NULL CHECK (event_key ~ '^[0-9a-f]{64}$'),
    provider_template_id VARCHAR(32) NOT NULL CHECK (provider_template_id ~ '^[0-9]{1,32}$'),
    template_name VARCHAR(128) NOT NULL CHECK (template_name ~ '^[a-z0-9_]{1,128}$'),
    template_language VARCHAR(32) NOT NULL CHECK (template_language ~ '^[a-z]{2,3}([_-][A-Za-z]{2,8})?$'),
    event_type VARCHAR(32) NOT NULL CHECK (event_type IN (
        'TEMPLATE_QUALITY','TEMPLATE_CATEGORY_PENDING','TEMPLATE_CATEGORY_APPLIED')),
    previous_value VARCHAR(24) NOT NULL,
    new_value VARCHAR(24) NOT NULL,
    provider_timestamp TIMESTAMPTZ NOT NULL,
    scheduled_at TIMESTAMPTZ,
    payload_digest VARCHAR(64) NOT NULL CHECK (payload_digest ~ '^[0-9a-f]{64}$'),
    processing_status VARCHAR(16) NOT NULL DEFAULT 'RECEIVED'
        CHECK (processing_status IN ('RECEIVED','PROCESSED','IGNORED')),
    processing_reason VARCHAR(64),
    received_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processed_at TIMESTAMPTZ,
    CONSTRAINT uq_whatsapp_template_signal_tenant_event UNIQUE (tenant_id,event_key),
    CONSTRAINT uq_whatsapp_template_signal_provider_time
        UNIQUE (tenant_id,provider_template_id,provider_timestamp,event_type),
    CONSTRAINT chk_whatsapp_template_signal_values CHECK (
        (event_type='TEMPLATE_QUALITY'
            AND previous_value IN ('GREEN','YELLOW','RED','UNKNOWN')
            AND new_value IN ('GREEN','YELLOW','RED','UNKNOWN')
            AND scheduled_at IS NULL)
        OR
        (event_type='TEMPLATE_CATEGORY_PENDING'
            AND previous_value IN ('UTILITY','MARKETING','AUTHENTICATION')
            AND new_value IN ('UTILITY','MARKETING','AUTHENTICATION')
            AND scheduled_at IS NOT NULL)
        OR
        (event_type='TEMPLATE_CATEGORY_APPLIED'
            AND previous_value IN ('UTILITY','MARKETING','AUTHENTICATION')
            AND new_value IN ('UTILITY','MARKETING','AUTHENTICATION')
            AND scheduled_at IS NULL)
    ),
    CONSTRAINT chk_whatsapp_template_signal_processing_time CHECK (
        (processing_status='RECEIVED' AND processed_at IS NULL)
        OR (processing_status IN ('PROCESSED','IGNORED') AND processed_at IS NOT NULL)
    )
);

CREATE INDEX idx_whatsapp_template_signal_received
    ON whatsapp_template_signal_webhook_events(received_at)
    WHERE processing_status='RECEIVED';
CREATE INDEX idx_whatsapp_template_signal_tenant_template_time
    ON whatsapp_template_signal_webhook_events(tenant_id,provider_template_id,provider_timestamp DESC);

COMMENT ON TABLE whatsapp_template_signal_webhook_events IS
    'Deduplicated normalized Meta template quality/category signals. Raw callback bodies and free-text provider descriptions are never stored.';
COMMENT ON COLUMN whatsapp_templates.provider_category_sync_at IS
    'Provider last_updated_time from the latest accepted Graph API template snapshot; compared with category webhook timestamps before applying sync data.';
COMMENT ON COLUMN whatsapp_templates.provider_quality_score IS
    'Meta template quality score only; it is not a phone-number throughput tier and does not independently determine approval status.';
