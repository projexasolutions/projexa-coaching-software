-- Protect recipient identifiers for new queue records without rewriting legacy plaintext rows.
ALTER TABLE whatsapp_messages ADD COLUMN recipient_hash VARCHAR(64);
ALTER TABLE whatsapp_messages ADD COLUMN recipient_ciphertext TEXT;
ALTER TABLE whatsapp_messages ALTER COLUMN recipient_e164 DROP NOT NULL;

ALTER TABLE whatsapp_messages ADD CONSTRAINT chk_whatsapp_recipient_protection
CHECK (
    (recipient_e164 IS NOT NULL AND recipient_hash IS NULL AND recipient_ciphertext IS NULL)
    OR
    (recipient_e164 IS NULL AND recipient_hash IS NOT NULL
        AND recipient_hash ~ '^[0-9a-f]{64}$'
        AND recipient_ciphertext IS NOT NULL
        AND octet_length(recipient_ciphertext) <= 4096)
);

CREATE INDEX idx_whatsapp_messages_recipient_hash
    ON whatsapp_messages(tenant_id,recipient_hash)
    WHERE recipient_hash IS NOT NULL;
