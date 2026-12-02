package com.projexa.coaching.whatsapp;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.*;

@Service
public class WhatsAppConsentService {
    private static final Set<String> OPT_IN_SOURCES = Set.of("WEB_FORM","SIGNED_FORM","IN_PERSON","SELF_SERVICE","ADMIN_RECORDED");
    private static final Set<String> OPT_OUT_SOURCES = Set.of("USER_REQUEST","INBOUND_KEYWORD","STAFF","API");
    private final JdbcTemplate db;
    private final WhatsAppCredentialCipher cipher;
    public WhatsAppConsentService(JdbcTemplate db, WhatsAppCredentialCipher cipher) { this.db=db; this.cipher=cipher; }

    @Transactional
    public Map<String,Object> optIn(UUID tenantId,String rawRecipient,String rawSource,String rawReference) {
        String recipient=recipient(rawRecipient), source=source(rawSource,OPT_IN_SOURCES), reference=reference(rawReference,true);
        String hash=cipher.fingerprint(tenantId,recipient), encrypted=cipher.encrypt(tenantId,recipient);
        lockRecipientConsent(tenantId,hash);
        db.update("""
            insert into whatsapp_consents(tenant_id,recipient_hash,recipient_ciphertext,consent_status,consented_at,consent_source,consent_reference,revoked_at)
            values(?,?,?,'CONSENTED',now(),?,?,null)
            on conflict(tenant_id,recipient_hash) do update set recipient_ciphertext=excluded.recipient_ciphertext,
                consent_status='CONSENTED',consented_at=now(),consent_source=excluded.consent_source,
                consent_reference=excluded.consent_reference,revoked_at=null,updated_at=now()
            """,tenantId,hash,encrypted,source,reference);
        db.update("insert into whatsapp_consent_events(tenant_id,recipient_hash,event_type,source,source_reference) values(?,?, 'OPT_IN',?,?)",tenantId,hash,source,reference);
        return response("CONSENTED",recipient,Instant.now().toString(),source,null);
    }

    @Transactional
    public Map<String,Object> optOut(UUID tenantId,String rawRecipient,String rawSource,String rawReference) {
        String recipient=recipient(rawRecipient), source=source(rawSource,OPT_OUT_SOURCES), reference=reference(rawReference,false);
        String hash=cipher.fingerprint(tenantId,recipient), encrypted=cipher.encrypt(tenantId,recipient);
        lockRecipientConsent(tenantId,hash);
        db.update("""
            insert into whatsapp_consents(tenant_id,recipient_hash,recipient_ciphertext,consent_status,revoked_at)
            values(?,?,?,'REVOKED',now())
            on conflict(tenant_id,recipient_hash) do update set recipient_ciphertext=excluded.recipient_ciphertext,
                consent_status='REVOKED',revoked_at=now(),updated_at=now()
            """,tenantId,hash,encrypted);
        db.update("insert into whatsapp_consent_events(tenant_id,recipient_hash,event_type,source,source_reference) values(?,?, 'OPT_OUT',?,?)",tenantId,hash,source,reference);
        return response("REVOKED",recipient,null,null,Instant.now().toString());
    }

    /**
     * Shared transaction-level lock used by the final dispatch boundary. An opt-out that
     * acquires this lock first is visible to the sender; an in-flight bounded send that
     * acquires it first completes before the opt-out transaction can commit.
     */
    private void lockRecipientConsent(UUID tenantId,String recipientHash) {
        db.queryForList("select pg_advisory_xact_lock(hashtext(?::text),hashtext(?::text))",
            tenantId.toString(),recipientHash);
    }

    @Transactional(readOnly=true)
    public Map<String,Object> status(UUID tenantId,String rawRecipient) {
        String recipient=recipient(rawRecipient), hash=cipher.fingerprint(tenantId,recipient);
        List<Map<String,Object>> rows=db.queryForList("""
            select consent_status,consented_at,consent_source,revoked_at from whatsapp_consents
            where tenant_id=? and recipient_hash=?
            """,tenantId,hash);
        if(rows.isEmpty())return response("NOT_RECORDED",recipient,null,null,null);
        Map<String,Object> row=rows.get(0);
        return response(String.valueOf(row.get("consent_status")),recipient,timestamp(row.get("consented_at")),value(row,"consent_source"),timestamp(row.get("revoked_at")));
    }

    private Map<String,Object> response(String status,String recipient,String consentedAt,String source,String revokedAt){
        Map<String,Object> out=new LinkedHashMap<>();out.put("status",status);out.put("recipientMasked",mask(recipient));
        out.put("consentedAt",consentedAt);out.put("consentSource",source);out.put("revokedAt",revokedAt);return out;
    }
    private String recipient(String value){if(value==null||!value.trim().matches("^\\+[1-9][0-9]{7,14}$"))throw new IllegalArgumentException("Recipient must be a valid E.164 number.");return value.trim();}
    private String source(String value,Set<String> allowed){String normalized=value==null?"":value.trim().toUpperCase(Locale.ROOT);if(!allowed.contains(normalized))throw new IllegalArgumentException("Consent source is invalid.");return normalized;}
    private String reference(String value,boolean required){String normalized=value==null?"":value.trim();if(required&&!normalized.matches("^[A-Za-z0-9._:/-]{4,128}$"))throw new IllegalArgumentException("Consent evidence reference is required and must be 4 to 128 safe characters.");if(!required&&!normalized.isEmpty()&&!normalized.matches("^[A-Za-z0-9._:/-]{1,128}$"))throw new IllegalArgumentException("Consent reference is invalid.");return normalized.isEmpty()?null:normalized;}
    private String mask(String recipient){return "+••••"+recipient.substring(recipient.length()-4);}
    private String timestamp(Object value){return value==null?null:value.toString();}
    private String value(Map<String,Object> row,String key){Object v=row.get(key);return v==null?null:v.toString();}
}