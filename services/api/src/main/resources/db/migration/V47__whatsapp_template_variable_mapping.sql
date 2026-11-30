ALTER TABLE whatsapp_templates ADD COLUMN variable_mapping_json JSONB NOT NULL DEFAULT '{}'::jsonb;
ALTER TABLE whatsapp_templates ADD CONSTRAINT chk_whatsapp_template_variable_mapping_json
CHECK (jsonb_typeof(variable_mapping_json)='object'
    AND jsonb_object_length(variable_mapping_json)<=20
    AND octet_length(variable_mapping_json::text)<=8192);