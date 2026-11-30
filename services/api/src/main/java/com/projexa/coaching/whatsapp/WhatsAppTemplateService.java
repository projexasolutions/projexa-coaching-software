package com.projexa.coaching.whatsapp;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Service
public class WhatsAppTemplateService {
    private final JdbcTemplate db;
    public WhatsAppTemplateService(JdbcTemplate db){this.db=db;}
    @Transactional
    public Map<String,Object> register(UUID tenantId,TemplateRequest request){
        validate(request);String category=request.category().trim().toUpperCase(Locale.ROOT);
        db.update("""
            insert into whatsapp_templates(tenant_id,template_name,template_language,category,expected_variable_count,provider_status)
            values(?,?,?,?,?,'PENDING_SYNC') on conflict(tenant_id,template_name,template_language) do nothing
            """,tenantId,request.templateName(),request.language(),category,request.expectedVariableCount());
        List<Map<String,Object>> rows=db.queryForList("""
            select id,template_name,template_language,category,expected_variable_count,provider_status,
                provider_template_id,provider_status_checked_at,provider_status_reason
            from whatsapp_templates where tenant_id=? and template_name=? and template_language=?
            """,tenantId,request.templateName(),request.language());
        if(rows.isEmpty())throw new IllegalStateException("WhatsApp template metadata was not persisted.");
        Map<String,Object> existing=rows.get(0);
        if(!category.equals(String.valueOf(existing.get("category")))||!Objects.equals(existing.get("expected_variable_count"),request.expectedVariableCount()))
            throw new IllegalArgumentException("Template metadata conflicts with the existing tenant template.");
        return new LinkedHashMap<>(existing);
    }
    @Transactional(readOnly=true)
    public List<Map<String,Object>> list(UUID tenantId){return db.queryForList("""
        select id,template_name,template_language,category,expected_variable_count,provider_status,
            provider_template_id,provider_status_checked_at,provider_status_reason,created_at,updated_at
        from whatsapp_templates where tenant_id=? order by template_name,template_language
        """,tenantId);}
    private void validate(TemplateRequest r){
        if(r==null||r.templateName()==null||!r.templateName().matches("^[a-z0-9_]{1,128}$"))throw new IllegalArgumentException("Template name is invalid.");
        if(r.language()==null||!r.language().matches("^[a-z]{2,3}([_-][A-Za-z]{2,8})?$"))throw new IllegalArgumentException("Template language is invalid.");
        if(r.category()==null||!Set.of("UTILITY","MARKETING","AUTHENTICATION").contains(r.category().trim().toUpperCase(Locale.ROOT)))throw new IllegalArgumentException("Template category is invalid.");
        if(r.expectedVariableCount()<0||r.expectedVariableCount()>20)throw new IllegalArgumentException("Template variable count must be between 0 and 20.");
    }
    public record TemplateRequest(String templateName,String language,String category,int expectedVariableCount){}
}