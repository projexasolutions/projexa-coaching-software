ALTER TABLE whatsapp_templates ADD COLUMN variable_mapping_json JSONB NOT NULL DEFAULT '{}'::jsonb;
ALTER TABLE whatsapp_templates ADD CONSTRAINT chk_whatsapp_template_variable_mapping_json
CHECK (CASE
    WHEN jsonb_typeof(variable_mapping_json)='object'
    THEN jsonb_array_length(jsonb_path_query_array(variable_mapping_json, '$.*'))<=20
         AND octet_length(variable_mapping_json::text)<=8192
    ELSE false
END);
