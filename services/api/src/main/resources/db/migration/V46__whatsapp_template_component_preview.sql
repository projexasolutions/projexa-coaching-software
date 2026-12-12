ALTER TABLE whatsapp_templates ADD COLUMN components_json JSONB;
ALTER TABLE whatsapp_templates ADD CONSTRAINT chk_whatsapp_template_components_json
CHECK (components_json IS NULL OR CASE
    WHEN jsonb_typeof(components_json)='array'
    THEN jsonb_array_length(components_json)<=10 AND octet_length(components_json::text)<=16384
    ELSE false
END);
