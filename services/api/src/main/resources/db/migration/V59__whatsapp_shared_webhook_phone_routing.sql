-- Ensure a provider phone number can be routed to at most one tenant within its WABA.
-- Duplicate existing mappings abort this forward-only migration; no rows are changed or removed.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM tenant_whatsapp_settings
        GROUP BY business_account_id, phone_number_id
        HAVING COUNT(*) > 1
    ) THEN
        RAISE EXCEPTION
            'Duplicate WhatsApp WABA/phone mappings exist; resolve tenant ownership before applying V59';
    END IF;
END $$;

CREATE UNIQUE INDEX uq_tenant_whatsapp_waba_phone
    ON tenant_whatsapp_settings(business_account_id, phone_number_id);

COMMENT ON INDEX uq_tenant_whatsapp_waba_phone IS
    'A Meta phone_number_id must map to exactly one tenant within its WABA for shared callback routing.';
