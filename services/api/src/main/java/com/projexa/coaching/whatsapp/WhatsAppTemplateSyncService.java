package com.projexa.coaching.whatsapp;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.util.List;
import java.util.Map;
import java.util.UUID;
@Service
public class WhatsAppTemplateSyncService {
    private final JdbcTemplate db;private final WhatsAppCredentialCipher cipher;private final MetaWhatsAppCloudApi provider;private final WhatsAppTemplateService templates;
    public WhatsAppTemplateSyncService(JdbcTemplate db,WhatsAppCredentialCipher cipher,MetaWhatsAppCloudApi provider,WhatsAppTemplateService templates){this.db=db;this.cipher=cipher;this.provider=provider;this.templates=templates;}
    public WhatsAppTemplateService.SyncSummary synchronize(UUID tenantId){
        List<Map<String,Object>> rows=db.queryForList("""
            select s.business_account_id,s.graph_api_version,s.access_token_ciphertext,s.enabled,s.connection_status
            from tenant_whatsapp_settings s
            join tenants t on t.id=s.tenant_id and t.status='ACTIVE'
            where s.tenant_id=?
            """,tenantId);
        if(rows.isEmpty())throw new IllegalArgumentException("WhatsApp is not configured for this tenant.");
        Map<String,Object> setting=rows.get(0);
        if(!Boolean.TRUE.equals(setting.get("enabled"))||!"CONNECTED".equals(setting.get("connection_status")))throw new IllegalArgumentException("WhatsApp must be enabled and connected before template synchronization.");
        String token=cipher.decrypt(tenantId,String.valueOf(setting.get("access_token_ciphertext")));
        MetaWhatsAppCloudApi.TemplateSyncResult result=provider.listTemplates(String.valueOf(setting.get("business_account_id")),token,String.valueOf(setting.get("graph_api_version")));
        if(!result.successful())throw new IllegalStateException(result.error()==null?"Meta template synchronization failed.":result.error());
        WhatsAppTemplateService.SyncSnapshot snapshot=new WhatsAppTemplateService.SyncSnapshot(
            value(setting,"business_account_id"),value(setting,"graph_api_version"),
            value(setting,"access_token_ciphertext"),Boolean.TRUE.equals(setting.get("enabled")),
            value(setting,"connection_status"));
        return templates.syncFromProvider(tenantId,result.templates(),snapshot);
    }
    private String value(Map<String,Object> row,String key){Object value=row.get(key);return value==null?null:value.toString();}
}
