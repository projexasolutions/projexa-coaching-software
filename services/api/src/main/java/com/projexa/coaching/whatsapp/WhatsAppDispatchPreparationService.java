package com.projexa.coaching.whatsapp;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

@Service
public class WhatsAppDispatchPreparationService {
    private static final TypeReference<Map<String,String>> PARAMETERS_TYPE = new TypeReference<>() {};
    private static final String SETTINGS_SQL = """
        select phone_number_id,graph_api_version,access_token_ciphertext
        from tenant_whatsapp_settings where tenant_id=? and enabled=true and connection_status='CONNECTED'
        """;
    private static final String TEMPLATE_SQL = """
        select components_json::text as components_json,variable_mapping_json::text as variable_mapping_json
        from whatsapp_templates where tenant_id=? and template_name=? and template_language=?
        """;

    private final JdbcTemplate db;
    private final WhatsAppCredentialCipher cipher;
    private final WhatsAppDispatchPolicyService policy;
    private final ObjectMapper mapper;
    private final WhatsAppTemplatePayloadBuilder builder;

    private final FinanceInvoiceReminderPreflightService financePreflight;

    @Autowired
    public WhatsAppDispatchPreparationService(JdbcTemplate db, WhatsAppCredentialCipher cipher,
            WhatsAppDispatchPolicyService policy, ObjectMapper mapper,
            FinanceInvoiceReminderPreflightService financePreflight) {
        this.db=db; this.cipher=cipher; this.policy=policy; this.mapper=mapper;
        this.builder=new WhatsAppTemplatePayloadBuilder(mapper);
        this.financePreflight=financePreflight;
    }

    public WhatsAppDispatchPreparationService(JdbcTemplate db, WhatsAppCredentialCipher cipher,
            WhatsAppDispatchPolicyService policy, ObjectMapper mapper) {
        this(db,cipher,policy,mapper,new FinanceInvoiceReminderPreflightService(db));
    }

    /** A preflight result only; this service does not call Meta or persist delivery status. */
    public record PreparedDispatch(UUID messageId, UUID tenantId, String phoneNumberId,
            String graphApiVersion, String accessToken, String recipient, String templateName,
            String language, JsonNode components) {
        /** Redact bearer credentials, recipient PII and payload values from generated diagnostic text. */
        @Override public String toString() {
            return "PreparedDispatch[messageId=" + messageId + ", tenantId=" + tenantId
                + ", phoneNumberId=" + phoneNumberId + ", graphApiVersion=" + graphApiVersion
                + ", accessToken=[REDACTED], recipient=[REDACTED], templateName=" + templateName
                + ", language=" + language + ", componentCount=" + (components == null ? 0 : components.size()) + "]";
        }
    }
    public record PreparationResult(PreparedDispatch prepared, String reasonCode) {
        public boolean ready() { return prepared != null && "READY".equals(reasonCode); }
        public static PreparationResult denied(String code) { return new PreparationResult(null,code); }
    }

    @Transactional(readOnly=true)
    public PreparationResult prepare(WhatsAppMessageClaimService.ClaimedMessage claim) {
        if (claim==null) return PreparationResult.denied("CLAIM_REQUIRED");
        if (claim.recipientHash()==null||claim.recipientCiphertext()==null)
            return PreparationResult.denied("LEGACY_RECIPIENT_NOT_PROTECTED");
        if (claim.parametersCiphertext()==null||claim.parametersDigest()==null)
            return PreparationResult.denied("LEGACY_PARAMETERS_NOT_PROTECTED");

        String recipient;
        String parameterJson;
        try {
            recipient=cipher.decrypt(claim.tenantId(),claim.recipientCiphertext());
            if (recipient==null||!recipient.matches("^\\+[1-9][0-9]{7,14}$")
                    ||!constantEquals(claim.recipientHash(),cipher.fingerprint(claim.tenantId(),recipient))) {
                return PreparationResult.denied("RECIPIENT_PROTECTION_INVALID");
            }
            parameterJson=cipher.decrypt(claim.tenantId(),claim.parametersCiphertext());
        } catch (RuntimeException invalidCiphertext) {
            return PreparationResult.denied("PROTECTED_PAYLOAD_DECRYPTION_FAILED");
        }
        if (parameterJson==null||!constantEquals(claim.parametersDigest(),digest(parameterJson)))
            return PreparationResult.denied("PARAMETERS_DIGEST_MISMATCH");

        Map<String,String> parameters;
        try {
            parameters=mapper.readValue(parameterJson,PARAMETERS_TYPE);
            if (parameters==null||parameters.size()>20) return PreparationResult.denied("INVALID_PARAMETERS");
            for (Map.Entry<String,String> entry:parameters.entrySet()) {
                if (entry.getKey()==null||!entry.getKey().matches("^[a-z][a-z0-9_]{0,63}$")
                        ||entry.getValue()==null||entry.getValue().length()>1024) return PreparationResult.denied("INVALID_PARAMETERS");
            }
        } catch (Exception invalidJson) { return PreparationResult.denied("INVALID_PARAMETERS"); }

        FinanceInvoiceReminderPreflightService.Result invoicePreflight =
                financePreflight.revalidate(claim,recipient,parameters);
        if (!invoicePreflight.allowed()) return PreparationResult.denied(invoicePreflight.reasonCode());
        parameters=invoicePreflight.parameters();

        List<Map<String,Object>> settings=db.queryForList(SETTINGS_SQL,claim.tenantId());
        if (settings.isEmpty()) return PreparationResult.denied("SETTINGS_DISABLED");
        Map<String,Object> setting=settings.get(0);
        String phoneId=value(setting,"phone_number_id"),version=value(setting,"graph_api_version");
        String tokenCipher=value(setting,"access_token_ciphertext");
        if (phoneId==null||!phoneId.matches("[0-9]{5,32}")||version==null||!version.matches("v[0-9]{1,3}\\.[0-9]{1,2}")||tokenCipher==null)
            return PreparationResult.denied("SETTINGS_INVALID");
        String token;
        try { token=cipher.decrypt(claim.tenantId(),tokenCipher); }
        catch (RuntimeException invalidCredential) { return PreparationResult.denied("PROVIDER_CREDENTIAL_DECRYPTION_FAILED"); }
        if (token==null||token.isBlank()) return PreparationResult.denied("PROVIDER_CREDENTIAL_MISSING");

        WhatsAppDispatchPolicyService.PolicyDecision decision=policy.evaluate(claim.tenantId(),recipient,
                claim.templateName(),claim.templateLanguage(),parameters);
        if (!decision.allowed()) return PreparationResult.denied(decision.reasonCode());

        List<Map<String,Object>> templates=db.queryForList(TEMPLATE_SQL,claim.tenantId(),claim.templateName(),claim.templateLanguage());
        if (templates.isEmpty()) return PreparationResult.denied("TEMPLATE_METADATA_MISSING");
        Map<String,Object> template=templates.get(0);
        Map<String,String> mapping;
        try { mapping=mapper.readValue(value(template,"variable_mapping_json"),PARAMETERS_TYPE); }
        catch (Exception invalidMapping) { return PreparationResult.denied("TEMPLATE_MAPPING_INVALID"); }
        JsonNode components;
        try { components=builder.build(value(template,"components_json"),mapping,parameters); }
        catch (IllegalArgumentException invalidPayload) { return PreparationResult.denied("TEMPLATE_PAYLOAD_INVALID"); }

        return new PreparationResult(new PreparedDispatch(claim.id(),claim.tenantId(),phoneId,version,
            token,recipient,claim.templateName(),claim.templateLanguage(),components),"READY");
    }

    private String digest(String json) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception ex) { throw new IllegalStateException("WhatsApp payload digest could not be calculated."); }
    }
    private boolean constantEquals(String left,String right) {
        return left!=null&&right!=null&&MessageDigest.isEqual(left.getBytes(StandardCharsets.US_ASCII),right.getBytes(StandardCharsets.US_ASCII));
    }
    private String value(Map<String,Object> row,String key) { Object v=row.get(key); return v==null?null:v.toString(); }
}
