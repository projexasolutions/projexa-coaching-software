package com.projexa.coaching.whatsapp;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
@Service
public class WhatsAppTemplateService {
    private static final Set<String> CATEGORIES=Set.of("UTILITY","MARKETING","AUTHENTICATION");
    private static final int MAX_COMPONENTS_JSON=16_384;
    private static final Pattern VARIABLE=Pattern.compile("\\{\\{([1-9][0-9]{0,1})\\}\\}");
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
                provider_template_id,provider_status_checked_at,provider_status_event_at,provider_status_reason,provider_status_event_key,
                components_json::text as components_json,variable_mapping_json::text as variable_mapping_json
            from whatsapp_templates where tenant_id=? and template_name=? and template_language=? for update
            """,tenantId,request.templateName(),request.language());
        if(rows.isEmpty())throw new IllegalStateException("WhatsApp template metadata was not persisted.");
        Map<String,Object> existing=rows.get(0);
        if(!category.equals(String.valueOf(existing.get("category")))||!Objects.equals(existing.get("expected_variable_count"),request.expectedVariableCount()))throw new IllegalArgumentException("Template metadata conflicts with the existing tenant template.");
        return new LinkedHashMap<>(existing);
    }
    @Transactional(readOnly=true) public List<Map<String,Object>> list(UUID tenantId){return db.queryForList("""
        select id,template_name,template_language,category,expected_variable_count,provider_status,
            provider_template_id,provider_status_checked_at,provider_status_event_at,provider_status_reason,provider_status_event_key,
            provider_quality_score,provider_quality_event_at,pending_category,pending_category_at,
            provider_category_event_at,provider_category_sync_at,components_json::text as components_json,
            variable_mapping_json::text as variable_mapping_json,created_at,updated_at
        from whatsapp_templates where tenant_id=? order by template_name,template_language
        """,tenantId);}
    @Transactional public Map<String,Object> saveVariableMapping(UUID tenantId,UUID templateId,Map<String,String> requested){
        Map<String,String> mapping=requested==null?Map.of():requested;
        if(mapping.size()>20)throw new IllegalArgumentException("Template variable mapping is limited to 20 slots.");
        List<Map<String,Object>> rows=db.queryForList("""
            select expected_variable_count,components_json::text as components_json
            from whatsapp_templates where tenant_id=? and id=? for update
            """,tenantId,templateId);
        if(rows.isEmpty())throw new IllegalArgumentException("Template was not found for this tenant.");
        Map<String,Object> row=rows.get(0);
        String components=row.get("components_json")==null?null:String.valueOf(row.get("components_json"));
        List<String> slots=componentSlots(components);
        int expected=number(row.get("expected_variable_count"));
        if(slots.size()!=expected)throw new IllegalArgumentException("Provider component metadata does not match the template variable count.");
        for(Map.Entry<String,String> entry:mapping.entrySet()){
            if(entry.getKey()==null||!slots.contains(entry.getKey()))throw new IllegalArgumentException("Mapping contains an unsupported component slot.");
            if(entry.getValue()==null||!entry.getValue().matches("^[a-z][a-z0-9_]{0,63}$"))throw new IllegalArgumentException("Logical variable keys must use lowercase snake-case identifiers.");
        }
        try{
            String serialized=mapper.writeValueAsString(mapping);
            int changed=db.update("update whatsapp_templates set variable_mapping_json=?::jsonb,updated_at=now() where tenant_id=? and id=?",serialized,tenantId,templateId);
            if(changed!=1)throw new IllegalArgumentException("Template was not found for this tenant.");
            Map<String,Object> result=new LinkedHashMap<>();
            result.put("templateId",templateId);result.put("variableMapping",mapping);result.put("componentSlots",slots);
            result.put("mappedCount",mapping.size());result.put("complete",mapping.size()==slots.size());
            return result;
        }catch(IllegalArgumentException ex){throw ex;}catch(Exception ex){throw new IllegalStateException("Template variable mapping could not be serialized.",ex);}
    }
    private int number(Object value){return value instanceof Number n?n.intValue():Integer.parseInt(String.valueOf(value));}
    private List<String> componentSlots(String json){
        return WhatsAppTemplateComponentSlots.parse(json);
    }
    private boolean validProviderTemplate(MetaWhatsAppCloudApi.ProviderTemplate item){
        if(item==null||item.id()==null||!item.id().matches("^[A-Za-z0-9_-]{1,128}$")
            ||item.name()==null||!item.name().matches("^[a-z0-9_]{1,128}$")
            ||item.language()==null||!item.language().matches("^[a-z]{2,3}([_-][A-Za-z]{2,8})?$")
            ||item.category()==null||!CATEGORIES.contains(item.category().trim().toUpperCase(Locale.ROOT))
            ||item.variableCount()<0||item.variableCount()>20||!validComponentsJson(item.componentsJson()))return false;
        try{return componentSlots(item.componentsJson()).size()==item.variableCount();}
        catch(IllegalArgumentException invalidSlots){return false;}
    }
    private boolean validComponentsJson(String json){
        if(json==null||json.isBlank()||json.length()>MAX_COMPONENTS_JSON)return false;
        try{
            JsonNode parsed=mapper.readTree(json);
            if(!parsed.isArray()||parsed.isEmpty()||parsed.size()>10)return false;
            int bodyCount=0;
            for(JsonNode component:parsed){
                if(!component.isObject()||!component.path("type").isTextual())return false;
                if("BODY".equalsIgnoreCase(component.path("type").asText())){
                    if(!component.path("text").isTextual()||component.path("text").asText().isBlank())return false;
                    bodyCount++;
                }
            }
            return bodyCount==1;
        }catch(Exception invalid){return false;}
    }
    private String mappedStatus(String status){String normalized=status==null?"":status.trim().toUpperCase(Locale.ROOT);return recognizedStatus(normalized)?normalized:"PENDING_SYNC";}
    private boolean recognizedStatus(String status){return status!=null&&Set.of("APPROVED","REJECTED","PAUSED").contains(status.trim().toUpperCase(Locale.ROOT));}
    @Transactional public SyncSummary syncFromProvider(UUID tenantId,List<MetaWhatsAppCloudApi.ProviderTemplate> providerTemplates,SyncSnapshot expected){
        if(tenantId==null||expected==null)throw new IllegalArgumentException("Tenant and provider-sync snapshot are required.");
        // Provider I/O runs outside a transaction. Revalidate and lock the tenant/configuration
        // before applying the response, using the final-send lock order: tenant -> settings -> templates.
        List<Map<String,Object>> tenantRows=db.queryForList(
            "select status from tenants where id=? for share",tenantId);
        if(tenantRows.size()!=1||!"ACTIVE".equals(String.valueOf(tenantRows.get(0).get("status"))))
            throw new IllegalStateException("Tenant is no longer active; provider template results were discarded.");
        List<Map<String,Object>> settingsRows=db.queryForList("""
            select business_account_id,graph_api_version,access_token_ciphertext,enabled,connection_status
            from tenant_whatsapp_settings where tenant_id=? for share
            """,tenantId);
        if(settingsRows.size()!=1)
            throw new IllegalStateException("WhatsApp configuration is no longer available; provider template results were discarded.");
        Map<String,Object> currentSettings=settingsRows.get(0);
        boolean unchanged=Objects.equals(expected.businessAccountId(),currentSettings.get("business_account_id"))
            &&Objects.equals(expected.graphApiVersion(),currentSettings.get("graph_api_version"))
            &&Objects.equals(expected.accessTokenCiphertext(),currentSettings.get("access_token_ciphertext"))
            &&expected.enabled()==Boolean.TRUE.equals(currentSettings.get("enabled"))
            &&Objects.equals(expected.connectionStatus(),currentSettings.get("connection_status"));
        if(!unchanged||!Boolean.TRUE.equals(currentSettings.get("enabled"))
                ||!"CONNECTED".equals(String.valueOf(currentSettings.get("connection_status"))))
            throw new IllegalStateException("WhatsApp configuration changed during template synchronization; provider results were discarded.");
        // Stable lock order prevents approval/mapping changes from racing final sends.
        db.queryForList("select id from whatsapp_templates where tenant_id=? order by template_name,template_language for update",tenantId);
        List<Map<String,Object>> previouslyApproved=db.queryForList("""
            select id,template_name,template_language from whatsapp_templates
            where tenant_id=? and provider_status='APPROVED'
            order by template_name,template_language
            """,tenantId);
        int synced=0,skipped=0;Set<String> keys=new HashSet<>();Instant checkedAt=Instant.now();
        for(MetaWhatsAppCloudApi.ProviderTemplate item:providerTemplates==null?List.<MetaWhatsAppCloudApi.ProviderTemplate>of():providerTemplates){
            if(!validProviderTemplate(item)||!keys.add(item.name()+"|"+item.language())){skipped++;continue;}
            String category=item.category().trim().toUpperCase(Locale.ROOT),status=mappedStatus(item.status());
            String reason=recognizedStatus(item.status())?null:"Provider status was not recognized; mapped to PENDING_SYNC.";
            db.update("""
                insert into whatsapp_templates(tenant_id,template_name,template_language,category,expected_variable_count,
                    provider_status,provider_template_id,provider_status_checked_at,provider_status_reason,provider_status_event_at,
                provider_category_sync_at,components_json)
                values(?,?,?,?,?,?,?,?,?,?,?,?::jsonb)
                on conflict(tenant_id,template_name,template_language) do update set
                    category=case
                        when (whatsapp_templates.provider_category_event_at is not null
                              and (excluded.provider_category_sync_at is null
                                   or excluded.provider_category_sync_at<=whatsapp_templates.provider_category_event_at))
                             or (whatsapp_templates.provider_category_sync_at is not null
                              and (excluded.provider_category_sync_at is null
                                   or excluded.provider_category_sync_at<=whatsapp_templates.provider_category_sync_at))
                             or (whatsapp_templates.pending_category is not null
                              and excluded.category=whatsapp_templates.category)
                            then whatsapp_templates.category
                        else excluded.category end,
                    provider_category_sync_at=case
                        when excluded.provider_category_sync_at is not null
                             and (whatsapp_templates.provider_category_sync_at is null
                                  or excluded.provider_category_sync_at>whatsapp_templates.provider_category_sync_at)
                            then excluded.provider_category_sync_at
                        else whatsapp_templates.provider_category_sync_at end,
                    pending_category=case
                        when excluded.provider_category_sync_at is not null
                             and (whatsapp_templates.provider_category_event_at is null
                                  or excluded.provider_category_sync_at>whatsapp_templates.provider_category_event_at)
                             and (whatsapp_templates.provider_category_sync_at is null
                                  or excluded.provider_category_sync_at>whatsapp_templates.provider_category_sync_at)
                             and (excluded.category is distinct from whatsapp_templates.category
                                  or excluded.category=whatsapp_templates.pending_category)
                            then null else whatsapp_templates.pending_category end,
                    pending_category_at=case
                        when excluded.provider_category_sync_at is not null
                             and (whatsapp_templates.provider_category_event_at is null
                                  or excluded.provider_category_sync_at>whatsapp_templates.provider_category_event_at)
                             and (whatsapp_templates.provider_category_sync_at is null
                                  or excluded.provider_category_sync_at>whatsapp_templates.provider_category_sync_at)
                             and (excluded.category is distinct from whatsapp_templates.category
                                  or excluded.category=whatsapp_templates.pending_category)
                            then null else whatsapp_templates.pending_category_at end,
                    expected_variable_count=excluded.expected_variable_count,
                    provider_status=case
                        when excluded.provider_status_event_at is null and whatsapp_templates.provider_status_event_at is not null
                            then whatsapp_templates.provider_status
                        when excluded.provider_status_event_at is not null and whatsapp_templates.provider_status_event_at is not null
                             and excluded.provider_status_event_at<=whatsapp_templates.provider_status_event_at
                            then whatsapp_templates.provider_status
                        else excluded.provider_status end,
                    provider_template_id=excluded.provider_template_id,
                    provider_status_checked_at=excluded.provider_status_checked_at,
                    provider_status_reason=case
                        when excluded.provider_status_event_at is null and whatsapp_templates.provider_status_event_at is not null
                            then whatsapp_templates.provider_status_reason
                        when excluded.provider_status_event_at is not null and whatsapp_templates.provider_status_event_at is not null
                             and excluded.provider_status_event_at<=whatsapp_templates.provider_status_event_at
                            then whatsapp_templates.provider_status_reason
                        else excluded.provider_status_reason end,
                    provider_status_event_at=case
                        when excluded.provider_status_event_at is not null
                             and (whatsapp_templates.provider_status_event_at is null
                                  or excluded.provider_status_event_at>whatsapp_templates.provider_status_event_at)
                            then excluded.provider_status_event_at
                        else whatsapp_templates.provider_status_event_at end,
                    provider_status_event_key=case
                        when excluded.provider_status_event_at is not null
                             and (whatsapp_templates.provider_status_event_at is null
                                  or excluded.provider_status_event_at>whatsapp_templates.provider_status_event_at)
                            then null
                        else whatsapp_templates.provider_status_event_key end,
                    variable_mapping_json=case when whatsapp_templates.components_json is distinct from excluded.components_json
                        then '{}'::jsonb else whatsapp_templates.variable_mapping_json end,
                    components_json=excluded.components_json,updated_at=now()
                """,tenantId,item.name(),item.language(),category,item.variableCount(),status,item.id(),Timestamp.from(checkedAt),reason,
                item.lastUpdatedAt()==null?null:Timestamp.from(item.lastUpdatedAt()),
                item.lastUpdatedAt()==null?null:Timestamp.from(item.lastUpdatedAt()),item.componentsJson());synced++;
        }
        String missingReason="Template was not present in the latest complete provider sync or returned invalid metadata; sending is paused.";
        for(Map<String,Object> existing:previouslyApproved) {
            String key=String.valueOf(existing.get("template_name"))+"|"+String.valueOf(existing.get("template_language"));
            if(!keys.contains(key)) {
                db.update("""
                    update whatsapp_templates
                    set provider_status='PAUSED',provider_status_checked_at=?,provider_status_reason=?,updated_at=now()
                    where tenant_id=? and id=? and provider_status='APPROVED'
                    """,Timestamp.from(checkedAt),missingReason,tenantId,existing.get("id"));
            }
        }
        return new SyncSummary(synced,skipped,checkedAt.toString());
    }
    private void validate(TemplateRequest r){
        if(r==null||r.templateName()==null||!r.templateName().matches("^[a-z0-9_]{1,128}$"))throw new IllegalArgumentException("Template name is invalid.");
        if(r.language()==null||!r.language().matches("^[a-z]{2,3}([_-][A-Za-z]{2,8})?$"))throw new IllegalArgumentException("Template language is invalid.");
        if(r.category()==null||!CATEGORIES.contains(r.category().trim().toUpperCase(Locale.ROOT)))throw new IllegalArgumentException("Template category is invalid.");
        if(r.expectedVariableCount()<0||r.expectedVariableCount()>20)throw new IllegalArgumentException("Template variable count must be between 0 and 20.");
    }
    public record SyncSnapshot(String businessAccountId,String graphApiVersion,String accessTokenCiphertext,boolean enabled,String connectionStatus){}
    public record TemplateRequest(String templateName,String language,String category,int expectedVariableCount){}
    public record SyncSummary(int synced,int skipped,String checkedAt){}
}