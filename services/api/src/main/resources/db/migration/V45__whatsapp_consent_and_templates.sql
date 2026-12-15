CREATE TABLE whatsapp_templates (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    template_name VARCHAR(128) NOT NULL CHECK (template_name ~ '^[a-z0-9_]{1,128}$'),
    template_language VARCHAR(32) NOT NULL CHECK (template_language ~ '^[a-z]{2,3}([_-][A-Za-z]{2,8})?$'),
    category VARCHAR(24) NOT NULL CHECK (category IN ('UTILITY','MARKETING','AUTHENTICATION')),
    expected_variable_count INTEGER NOT NULL DEFAULT 0 CHECK (expected_variable_count >= 0 AND expected_variable_count <= 20),
    provider_status VARCHAR(20) NOT NULL DEFAULT 'PENDING_SYNC' CHECK (provider_status IN ('PENDING_SYNC','APPROVED','REJECTED','PAUSED')),
    provider_template_id VARCHAR(128),
    provider_status_checked_at TIMESTAMPTZ,
    provider_status_reason VARCHAR(255),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_whatsapp_templates_tenant_name_language UNIQUE (tenant_id,template_name,template_language)
);
CREATE INDEX idx_whatsapp_templates_tenant_status ON whatsapp_templates(tenant_id,provider_status);

CREATE TABLE whatsapp_consents (
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    recipient_hash VARCHAR(64) NOT NULL CHECK (recipient_hash ~ '^[0-9a-f]{64}$'),
    recipient_ciphertext TEXT NOT NULL,
    consent_status VARCHAR(16) NOT NULL CHECK (consent_status IN ('CONSENTED','REVOKED')),
    consented_at TIMESTAMPTZ,
    consent_source VARCHAR(32),
    consent_reference VARCHAR(128),
    revoked_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id,recipient_hash),
    CHECK ((consent_status='CONSENTED' AND consented_at IS NOT NULL AND consent_source IS NOT NULL AND consent_reference IS NOT NULL AND revoked_at IS NULL)
        OR (consent_status='REVOKED' AND revoked_at IS NOT NULL))
);
CREATE INDEX idx_whatsapp_consents_tenant_status ON whatsapp_consents(tenant_id,consent_status);

CREATE TABLE whatsapp_consent_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES tenants(id) ON DELETE CASCADE,
    recipient_hash VARCHAR(64) NOT NULL CHECK (recipient_hash ~ '^[0-9a-f]{64}$'),
    event_type VARCHAR(16) NOT NULL CHECK (event_type IN ('OPT_IN','OPT_OUT')),
    source VARCHAR(32) NOT NULL,
    source_reference VARCHAR(128),
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_whatsapp_consent_events_tenant_recipient ON whatsapp_consent_events(tenant_id,recipient_hash,occurred_at DESC);

INSERT INTO permissions(code,description) VALUES
 ('whatsapp.templates.manage','Register and review tenant WhatsApp template metadata'),
 ('whatsapp.consent.manage','Record and revoke tenant WhatsApp recipient consent')
ON CONFLICT (code) DO NOTHING;
INSERT INTO role_permissions(role_id,permission_id)
SELECT r.id,p.id FROM roles r CROSS JOIN permissions p
WHERE r.code IN ('INSTITUTE_OWNER','INSTITUTE_ADMIN')
  AND p.code IN ('whatsapp.templates.manage','whatsapp.consent.manage')
ON CONFLICT DO NOTHING;