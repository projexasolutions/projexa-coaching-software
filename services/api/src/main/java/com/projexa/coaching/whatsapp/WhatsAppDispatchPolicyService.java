package com.projexa.coaching.whatsapp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class WhatsAppDispatchPolicyService {
    private final JdbcTemplate db;
    private final WhatsAppCredentialCipher cipher;
    private final ObjectMapper mapper;

    public WhatsAppDispatchPolicyService(JdbcTemplate db, WhatsAppCredentialCipher cipher, ObjectMapper mapper) {
        this.db = db;
        this.cipher = cipher;
        this.mapper = mapper;
    }

    public record PolicyDecision(boolean allowed, String reasonCode) {}

    @Transactional(readOnly = true)
    public PolicyDecision evaluate(UUID tenantId, String rawRecipient, String templateName, String language,
                                  Map<String, String> parameters) {
        if (rawRecipient == null || !rawRecipient.trim().matches("^\\+[1-9][0-9]{7,14}$")) return denied("INVALID_RECIPIENT");
        if (templateName == null || !templateName.matches("^[a-z0-9_]{1,128}$")
                || language == null || !language.matches("^[a-z]{2,3}([_-][A-Za-z]{2,8})?$")) {
            return denied("INVALID_TEMPLATE_REQUEST");
        }

        List<Map<String, Object>> settings = db.queryForList("""
            select w.enabled,w.connection_status,t.status as tenant_status
            from tenant_whatsapp_settings w
            join tenants t on t.id=w.tenant_id
            where w.tenant_id=?
            """, tenantId);
        if (settings.isEmpty()) return denied("SETTINGS_NOT_CONFIGURED");
        Map<String, Object> setting = settings.get(0);
        if (!"ACTIVE".equals(setting.get("tenant_status"))) return denied("TENANT_INACTIVE");
        if (!Boolean.TRUE.equals(setting.get("enabled")) || !"CONNECTED".equals(setting.get("connection_status"))) {
            return denied("SETTINGS_DISABLED");
        }

        List<Map<String, Object>> templates = db.queryForList("""
            select provider_status,expected_variable_count,components_json::text as components_json,
                variable_mapping_json::text as variable_mapping_json
            from whatsapp_templates where tenant_id=? and template_name=? and template_language=?
            """, tenantId, templateName, language);
        if (templates.isEmpty()) return denied("TEMPLATE_NOT_REGISTERED");
        Map<String, Object> template = templates.get(0);
        if (!"APPROVED".equals(template.get("provider_status"))) return denied("TEMPLATE_NOT_APPROVED");

        int expected = number(template.get("expected_variable_count"));
        List<String> slots;
        JsonNode mappingNode;
        try {
            slots = WhatsAppTemplateComponentSlots.parse(value(template, "components_json"));
            mappingNode = mapper.readTree(value(template, "variable_mapping_json"));
        } catch (Exception invalidMetadata) {
            return denied("TEMPLATE_MAPPING_INVALID");
        }
        if (slots.size() != expected) return denied("TEMPLATE_COMPONENTS_INVALID");
        if (mappingNode == null || !mappingNode.isObject() || mappingNode.size() != slots.size()) {
            return denied("TEMPLATE_MAPPING_INCOMPLETE");
        }
        Set<String> slotSet = new HashSet<>(slots);
        Set<String> mappedSlots = new HashSet<>();
        mappingNode.fieldNames().forEachRemaining(mappedSlots::add);
        if (!mappedSlots.equals(slotSet)) return denied("TEMPLATE_MAPPING_INCOMPLETE");

        Set<String> logicalVariables = new HashSet<>();
        for (String slot : slots) {
            JsonNode logical = mappingNode.get(slot);
            if (logical == null || !logical.isTextual()) return denied("TEMPLATE_MAPPING_INCOMPLETE");
            String key = logical.asText();
            if (!key.matches("^[a-z][a-z0-9_]{0,63}$")) return denied("TEMPLATE_MAPPING_INVALID");
            logicalVariables.add(key);
        }

        Map<String, String> safeParameters = parameters == null ? Map.of() : parameters;
        for (Map.Entry<String, String> entry : safeParameters.entrySet()) {
            if (entry.getKey() == null || !entry.getKey().matches("^[a-z][a-z0-9_]{0,63}$")
                    || entry.getValue() == null || entry.getValue().length() > 1024) {
                return denied("INVALID_PARAMETERS");
            }
        }
        if (!logicalVariables.equals(safeParameters.keySet())) return denied("VARIABLE_COUNT_MISMATCH");

        String hash = cipher.fingerprint(tenantId, rawRecipient.trim());
        List<Map<String, Object>> consent = db.queryForList("""
            select consent_status,consented_at,revoked_at from whatsapp_consents where tenant_id=? and recipient_hash=?
            """, tenantId, hash);
        if (consent.isEmpty()) return denied("CONSENT_NOT_FOUND");
        Map<String, Object> state = consent.get(0);
        if ("REVOKED".equals(state.get("consent_status"))) return denied("CONSENT_REVOKED");
        if (!"CONSENTED".equals(state.get("consent_status")) || state.get("consented_at") == null
                || state.get("revoked_at") != null) return denied("CONSENT_INVALID");
        return new PolicyDecision(true, "ELIGIBLE");
    }

    private int number(Object value) {
        return value instanceof Number n ? n.intValue() : Integer.parseInt(String.valueOf(value));
    }
    private String value(Map<String, Object> row, String key) {
        Object value = row.get(key);
        return value == null ? null : value.toString();
    }
    private PolicyDecision denied(String reason) { return new PolicyDecision(false, reason); }
}
