package com.projexa.coaching.whatsapp;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
public class WhatsAppDispatchPolicyService {
    private final JdbcTemplate db;private final WhatsAppCredentialCipher cipher;
    public WhatsAppDispatchPolicyService(JdbcTemplate db,WhatsAppCredentialCipher cipher){this.db=db;this.cipher=cipher;}
    public record PolicyDecision(boolean allowed,String reasonCode){}
    @Transactional(readOnly=true)
    public PolicyDecision evaluate(UUID tenantId,String rawRecipient,String templateName,String language,Map<String,String> parameters){
        if(rawRecipient==null||!rawRecipient.trim().matches("^\\+[1-9][0-9]{7,14}$"))return denied("INVALID_RECIPIENT");
        if(templateName==null||!templateName.matches("^[a-z0-9_]{1,128}$")||language==null||!language.matches("^[a-z]{2,3}([_-][A-Za-z]{2,8})?$"))return denied("INVALID_TEMPLATE_REQUEST");
        List<Map<String,Object>> settings=db.queryForList("select enabled,connection_status from tenant_whatsapp_settings where tenant_id=?",tenantId);
        if(settings.isEmpty())return denied("SETTINGS_NOT_CONFIGURED");
        Map<String,Object> setting=settings.get(0);
        if(!Boolean.TRUE.equals(setting.get("enabled"))||!"CONNECTED".equals(setting.get("connection_status")))return denied("SETTINGS_DISABLED");
        List<Map<String,Object>> templates=db.queryForList("""
            select provider_status,expected_variable_count from whatsapp_templates where tenant_id=? and template_name=? and template_language=?
            """,tenantId,templateName,language);
        if(templates.isEmpty())return denied("TEMPLATE_NOT_REGISTERED");
        Map<String,Object> template=templates.get(0);
        if(!"APPROVED".equals(template.get("provider_status")))return denied("TEMPLATE_NOT_APPROVED");
        Map<String,String> safeParameters=parameters==null?Map.of():parameters;
        Object count=template.get("expected_variable_count");int expected=count instanceof Number n?n.intValue():Integer.parseInt(String.valueOf(count));
        if(expected!=safeParameters.size())return denied("VARIABLE_COUNT_MISMATCH");
        String hash=cipher.fingerprint(tenantId,rawRecipient.trim());
        List<Map<String,Object>> consent=db.queryForList("""
            select consent_status,consented_at,revoked_at from whatsapp_consents where tenant_id=? and recipient_hash=?
            """,tenantId,hash);
        if(consent.isEmpty())return denied("CONSENT_NOT_FOUND");
        Map<String,Object> state=consent.get(0);
        if("REVOKED".equals(state.get("consent_status")))return denied("CONSENT_REVOKED");
        if(!"CONSENTED".equals(state.get("consent_status"))||state.get("consented_at")==null||state.get("revoked_at")!=null)return denied("CONSENT_INVALID");
        return new PolicyDecision(true,"ELIGIBLE");
    }
    private PolicyDecision denied(String reason){return new PolicyDecision(false,reason);}
}