package com.projexa.coaching.whatsapp;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.Map;
import java.util.UUID;
@Service
public class WhatsAppTemplateSyncService {
    private final JdbcTemplate db;private final WhatsAppCredentialCipher cipher;private final MetaWhatsAppCloudApi provider;private final WhatsAppTemplateService templates;
    public WhatsAppTemplateSyncService(JdbcTemplate db,WhatsAppCredentialCipher cipher,MetaWhatsAppCloudApi provider,WhatsAppTemplateService templates){this.db=db;this.cipher=cipher;this.provider=provider;this.templates=templates;}
    @Transactional
    public WhatsAppTemplateService.SyncSummary synchronize(UUID tenantId){
        List<Map<String,Object>> rows=db.queryForList("""
            select business_account_id,graph_api_version,access_token_ciphertext,enabled,connection_status
            from tenant_whatsapp_settings where tenant_id=? for share
            """,tenantId);
        if(rows.isEmpty())throw new IllegalArgumentException("WhatsApp is not configured for this tenant.");
        Map<String,Object> setting=rows.get(0);
        // Hold current template rows while Meta status is fetched and committed.
        db.queryForList("select id from whatsapp_templates where tenant_id=? order by template_name,template_language for update",tenantId);
        if(!Boolean.TRUE.equals(setting.get("enabled"))||!"CONNECTED".equals(setting.get("connection_status")))throw new IllegalArgumentException("WhatsApp must be enabled and connected before template synchronization.");
        String token=cipher.decrypt(tenantId,String.valueOf(setting.get("access_token_ciphertext")));
        MetaWhatsAppCloudApi.TemplateSyncResult result=provider.listTemplates(String.valueOf(setting.get("business_account_id")),token,String.valueOf(setting.get("graph_api_version")));
        if(!result.successful())throw new IllegalStateException(result.error()==null?"Meta template synchronization failed.":result.error());
        return templates.syncFromProvider(tenantId,result.templates());
    }
}
