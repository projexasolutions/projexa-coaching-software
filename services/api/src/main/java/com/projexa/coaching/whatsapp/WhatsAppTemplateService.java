package com.projexa.coaching.whatsapp;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
@Service
public class WhatsAppTemplateService {
    private static final Set<String> CATEGORIES=Set.of("UTILITY","MARKETING","AUTHENTICATION");
    private static final int MAX_COMPONENTS_JSON=16_384;
    private final JdbcTemplate db;private final ObjectMapper mapper=new ObjectMapper();
    public WhatsAppTemplateService(JdbcTemplate db){this.db=db;}
    @Transactional public Map<String,Object> register(UUID tenantId,TemplateRequest request){
        validate(request);String category=request.category().trim().toUpperCase(Locale.ROOT);
        db.update("""
            insert into whatsapp_templates(tenant_id,template_name,template_language,category,expected_variable_count,provider_status)
            values(?,?,?,?,?,'PENDING_SYNC') on conflict(tenant_id,template_name,template_language) do nothing
            """,tenantId,request.templateName(),request.language(),category,request.expectedVariableCount());
        List<Map<String,Object>> rows=db.queryForList("""
            select id,template_name,template_language,category,expected_variable_count,provider_status,
                provider_template_id,provider_status_checked_at,provider_status_reason,components_json::text as components_json
            from whatsapp_templates where tenant_id=? and template_name=? and template_language=?
            """,tenantId,request.templateName(),request.language());
        if(rows.isEmpty())throw new IllegalStateException("WhatsApp template metadata was not persisted.");
        Map<String,Object> existing=rows.get(0);
        if(!category.equals(String.valueOf(existing.get("category")))||!Objects.equals(existing.get("expected_variable_count"),request.expectedVariableCount()))throw new IllegalArgumentException("Template metadata conflicts with the existing tenant template.");
        return new LinkedHashMap<>(existing);
    }
    @Transactional(readOnly=true) public List<Map<String,Object>> list(UUID tenantId){return db.queryForList("""
        select id,template_name,template_language,category,expected_variable_count,provider_status,
            provider_template_id,provider_status_checked_at,provider_status_reason,components_json::text as components_json,created_at,updated_at
        from whatsapp_templates where tenant_id=? order by template_name,template_language
        """,tenantId);}
    @Transactional public SyncSummary syncFromProvider(UUID tenantId,List<MetaWhatsAppCloudApi.ProviderTemplate> providerTemplates){
        int synced=0,skipped=0;Set<String> keys=new HashSet<>();Instant checkedAt=Instant.now();
        for(MetaWhatsAppCloudApi.ProviderTemplate item:providerTemplates==null?List.<MetaWhatsAppCloudApi.ProviderTemplate>of():providerTemplates){
            if(!validProviderTemplate(item)||!keys.add(item.name()+"|"+item.language())){skipped++;continue;}
            String category=item.category().trim().toUpperCase(Locale.ROOT),status=mappedStatus(item.status());
            String reason=recognizedStatus(item.status())?null:"Provider status was not recognized; mapped to PENDING_SYNC.";
            db.update("""
                insert into whatsapp_templates(tenant_id,template_name,template_language,category,expected_variable_count,
                    provider_status,provider_template_id,provider_status_checked_at,provider_status_reason,components_json)
                values(?,?,?,?,?,?,?,?,?,?::jsonb)
                on conflict(tenant_id,template_name,template_language) do update set
                    category=excluded.category,expected_variable_count=excluded.expected_variable_count,
                    provider_status=excluded.provider_status,provider_template_id=excluded.provider_template_id,
                    provider_status_checked_at=excluded.provider_status_checked_at,
                    provider_status_reason=excluded.provider_status_reason,components_json=excluded.components_json,updated_at=now()
                """,tenantId,item.name(),item.language(),category,item.variableCount(),status,item.id(),Timestamp.from(checkedAt),reason,item.componentsJson());synced++;
        }
        return new SyncSummary(synced,skipped,checkedAt.toString());
    }
    private boolean validProviderTemplate(MetaWhatsAppCloudApi.ProviderTemplate item){
        return item!=null&&item.id()!=null&&item.id().matches("^[A-Za-z0-9_-]{1,128}$")
            &&item.name()!=null&&item.name().matches("^[a-z0-9_]{1,128}$")
            &&item.language()!=null&&item.language().matches("^[a-z]{2,3}([_-][A-Za-z]{2,8})?$")
            &&item.category()!=null&&CATEGORIES.contains(item.category().trim().toUpperCase(Locale.ROOT))
            &&item.variableCount()>=0&&item.variableCount()<=20&&validComponentsJson(item.componentsJson());
    }
    private boolean validComponentsJson(String json){
        if(json==null||json.isBlank()||json.length()>MAX_COMPONENTS_JSON)return false;
        try{JsonNode parsed=mapper.readTree(json);return parsed.isArray()&&parsed.size()<=10;}catch(Exception invalid){return false;}
    }
    private String mappedStatus(String status){String normalized=status==null?"":status.trim().toUpperCase(Locale.ROOT);return recognizedStatus(normalized)?normalized:"PENDING_SYNC";}
    private boolean recognizedStatus(String status){return status!=null&&Set.of("APPROVED","REJECTED","PAUSED").contains(status.trim().toUpperCase(Locale.ROOT));}
    private void validate(TemplateRequest r){
        if(r==null||r.templateName()==null||!r.templateName().matches("^[a-z0-9_]{1,128}$"))throw new IllegalArgumentException("Template name is invalid.");
        if(r.language()==null||!r.language().matches("^[a-z]{2,3}([_-][A-Za-z]{2,8})?$"))throw new IllegalArgumentException("Template language is invalid.");
        if(r.category()==null||!CATEGORIES.contains(r.category().trim().toUpperCase(Locale.ROOT)))throw new IllegalArgumentException("Template category is invalid.");
        if(r.expectedVariableCount()<0||r.expectedVariableCount()>20)throw new IllegalArgumentException("Template variable count must be between 0 and 20.");
    }
    public record TemplateRequest(String templateName,String language,String category,int expectedVariableCount){}
    public record SyncSummary(int synced,int skipped,String checkedAt){}
}
