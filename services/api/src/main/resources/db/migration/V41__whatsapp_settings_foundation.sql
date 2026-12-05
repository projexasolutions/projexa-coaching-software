CREATE TABLE tenant_whatsapp_settings (
 tenant_id UUID PRIMARY KEY REFERENCES tenants(id) ON DELETE CASCADE,
 phone_number_id VARCHAR(32) NOT NULL,
 business_account_id VARCHAR(32) NOT NULL,
 graph_api_version VARCHAR(10) NOT NULL,
 access_token_ciphertext TEXT NOT NULL,
 app_secret_ciphertext TEXT NOT NULL,
 webhook_verify_token_ciphertext TEXT NOT NULL,
 enabled BOOLEAN NOT NULL DEFAULT FALSE,
 connection_status VARCHAR(20) NOT NULL DEFAULT 'NOT_TESTED' CHECK (connection_status IN ('NOT_TESTED','CONNECTED','FAILED')),
 verified_phone_number VARCHAR(80),
 verified_name VARCHAR(255),
 connection_error VARCHAR(255),
 last_checked_at TIMESTAMPTZ,
 created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
 updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_tenant_whatsapp_enabled ON tenant_whatsapp_settings(tenant_id,enabled);
INSERT INTO permissions(code,description) VALUES ('whatsapp.settings.manage','Configure and test tenant WhatsApp Cloud API credentials') ON CONFLICT (code) DO NOTHING;
INSERT INTO role_permissions(role_id,permission_id)
SELECT r.id,p.id FROM roles r CROSS JOIN permissions p
WHERE r.code IN ('INSTITUTE_OWNER','INSTITUTE_ADMIN') AND p.code='whatsapp.settings.manage'
ON CONFLICT DO NOTHING;
