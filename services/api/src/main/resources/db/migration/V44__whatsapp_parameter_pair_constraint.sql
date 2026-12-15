ALTER TABLE whatsapp_messages ADD CONSTRAINT chk_whatsapp_parameters_pair_strict
    CHECK ((parameters_ciphertext IS NULL AND parameters_digest IS NULL)
        OR (parameters_ciphertext IS NOT NULL AND parameters_digest IS NOT NULL
            AND parameters_digest ~ '^[0-9a-f]{64}$'));
