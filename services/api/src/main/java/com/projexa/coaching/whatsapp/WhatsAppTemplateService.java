package com.projexa.coaching.whatsapp;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.sql.Timestamp;
import java.sql.Types;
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
                provider_template_id,provider_status_checked_at,provider_status_reason,
                components_json::text as components_json,variable_mapping_json::text as variable_mapping_json
            from whatsapp_templates where tenant_id=? and template_name=? and template_language=?
            """,tenantId,request.templateName(),request.language());
        if(rows.isEmpty())throw new IllegalStateException("WhatsApp template metadata was not persisted.");
        Map<String,Object> existing=rows.get(0);
        if(!category.equals(String.valueOf(existing.get("category")))||!Objects.equals(existing.get("expected_variable_count"),request.expectedVariableCount()))throw new IllegalArgumentException("Template metadata conflicts with the existing tenant template.");
        return new LinkedHashMap<>(existing);
    }
    @Transactional(readOnly=true) public List<Map<String,Object>> list(UUID tenantId){return db.queryForList("""
        select id,template_name,template_language,category,expected_variable_count,provider_status,
            provider_template_id,provider_status_checked_at,provider_status_reason,components_json::text as components_json,
            variable_mapping_json::text as variable_mapping_json,created_at,updated_at
        from whatsapp_templates where tenant_id=? order by template_name,template_language
        """,tenantId);}
    @Transactional public Map<String,Object> saveVariableMapping(UUID tenantId,UUID templateId,Map<String,String> requested){
        Map<String,String> mapping=requested==null?Map.of():requested;
        if(mapping.size()>20)throw new IllegalArgumentException("Template variable mapping is limited to 20 slots.");
        List<Map<String,Object>> rows=db.queryForList("""
            select expected_variable_count,components_json::text as components_json
            from whatsapp_templates where tenant_id=? and id=?
            """,new Object[]{tenantId,templateId},new int[]{Types.OTHER,Types.OTHER});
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
        if(json==null||json.isBlank())return List.of();
        try{
            JsonNode root=mapper.readTree(json);if(!root.isArray())throw new IllegalArgumentException("Template component metadata must be an array.");
            LinkedHashSet<String> all=new LinkedHashSet<>();
            for(JsonNode component:root){
                String type=component.path("type").asText("").toUpperCase(Locale.ROOT);
                LinkedHashSet<String> local=new LinkedHashSet<>();
                if(("BODY".equals(type)||"HEADER".equals(type))&&component.path("text").isTextual())addTextSlots(local,type,component.path("text").asText());
                else if("BUTTONS".equals(type)&&component.path("buttons").isArray()){
                    int buttonIndex=0;
                    for(JsonNode button:component.path("buttons")){
                        String buttonText=button.path("text").asText("");
                        if(hasVariables(buttonText))throw new IllegalArgumentException("Dynamic button text is unsupported.");
                        if("URL".equalsIgnoreCase(button.path("type").asText(""))&&button.path("url").isTextual()){
                            Matcher matcher=VARIABLE.matcher(button.path("url").asText());
                            while(matcher.find())local.add("BUTTON_"+buttonIndex+"_URL_"+validateIndex(matcher.group(1)));
                        }
                        buttonIndex++;
                    }
                }else if(hasVariables(component.path("text").asText("")))throw new IllegalArgumentException("Variables in unsupported components are rejected.");
                for(String slot:local)if(!all.add(slot))throw new IllegalArgumentException("Template component metadata contains ambiguous variable slots.");
                if(all.size()>20)throw new IllegalArgumentException("Template variable slots are limited to 20.");
            }
            return List.copyOf(all);
        }catch(IllegalArgumentException ex){throw ex;}catch(Exception ex){throw new IllegalArgumentException("Template component metadata is invalid.",ex);}
    }
    private void addTextSlots(Set<String> slots,String prefix,String text){
        Matcher matcher=VARIABLE.matcher(text);while(matcher.find())slots.add(prefix+"_"+validateIndex(matcher.group(1)));
    }
    private boolean hasVariables(String text){return text!=null&&VARIABLE.matcher(text).find();}
    private int validateIndex(String raw){
        int index=Integer.parseInt(raw);if(index<1||index>20||!Integer.toString(index).equals(raw))throw new IllegalArgumentException("Template variable index is unsupported.");return index;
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
                    provider_status_reason=excluded.provider_status_reason,
                    variable_mapping_json=case when whatsapp_templates.components_json is distinct from excluded.components_json
                        then '{}'::jsonb else whatsapp_templates.variable_mapping_json end,
                    components_json=excluded.components_json,updated_at=now()
                """,tenantId,item.name(),item.language(),category,item.variableCount(),status,item.id(),Timestamp.from(checkedAt),reason,item.componentsJson());synced++;
        }
        return new SyncSummary(synced,skipped,checkedAt.toString());
    }
    private void validate(TemplateRequest r){
        if(r==null||r.templateName()==null||!r.templateName().matches("^[a-z0-9_]{1,128}$"))throw new IllegalArgumentException("Template name is invalid.");
        if(r.language()==null||!r.language().matches("^[a-z]{2,3}([_-][A-Za-z]{2,8})?$"))throw new IllegalArgumentException("Template language is invalid.");
        if(r.category()==null||!CATEGORIES.contains(r.category().trim().toUpperCase(Locale.ROOT)))throw new IllegalArgumentException("Template category is invalid.");
        if(r.expectedVariableCount()<0||r.expectedVariableCount()>20)throw new IllegalArgumentException("Template variable count must be between 0 and 20.");
    }
    public record TemplateRequest(String templateName,String language,String category,int expectedVariableCount){}
    public record SyncSummary(int synced,int skipped,String checkedAt){}
}