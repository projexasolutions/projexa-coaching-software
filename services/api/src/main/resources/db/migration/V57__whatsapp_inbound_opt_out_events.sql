-- Persist only recognized inbound opt-out commands; never store inbound message bodies or raw sender numbers.
CREATE TABLE whatsapp_inbound_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id),
    provider_message_id VARCHAR(128) NOT NULL,
    event_key VARCHAR(64) NOT NULL CHECK (event_key ~ '^[0-9a-f]{64}$'),
    sender_hash VARCHAR(64) NOT NULL CHECK (sender_hash ~ '^[0-9a-f]{64}$'),
    opt_out_keyword VARCHAR(16) NOT NULL
        CHECK (opt_out_keyword IN ('STOP','STOP_ALL','UNSUBSCRIBE','CANCEL','END','QUIT')),
    provider_timestamp TIMESTAMPTZ NOT NULL,
    payload_digest VARCHAR(64) NOT NULL CHECK (payload_digest ~ '^[0-9a-f]{64}$'),
    consent_source_reference VARCHAR(64) NOT NULL CHECK (consent_source_reference ~ '^[0-9a-f]{64}$'),
    received_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_whatsapp_inbound_tenant_provider_message UNIQUE (tenant_id,provider_message_id),
    CONSTRAINT uq_whatsapp_inbound_tenant_event UNIQUE (tenant_id,event_key)
);

CREATE INDEX idx_whatsapp_inbound_tenant_sender_time
    ON whatsapp_inbound_events(tenant_id,sender_hash,received_at DESC);

COMMENT ON TABLE whatsapp_inbound_events IS
    'Deduplicated inbound opt-out commands only. Raw sender numbers and message text are never persisted.';
COMMENT ON COLUMN whatsapp_inbound_events.consent_source_reference IS
    'SHA-256 reference derived from the provider message ID; used as INBOUND_KEYWORD consent evidence without storing message text.';
