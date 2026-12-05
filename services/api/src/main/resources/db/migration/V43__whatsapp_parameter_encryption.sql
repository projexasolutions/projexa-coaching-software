ALTER TABLE whatsapp_messages ADD COLUMN parameters_ciphertext TEXT;
ALTER TABLE whatsapp_messages ADD COLUMN parameters_digest VARCHAR(64);
ALTER TABLE whatsapp_messages ADD CONSTRAINT chk_whatsapp_parameters_ciphertext_digest
    CHECK ((parameters_ciphertext IS NULL AND parameters_digest IS NULL)
        OR (parameters_ciphertext IS NOT NULL AND parameters_digest ~ '^[0-9a-f]{64}$'));
