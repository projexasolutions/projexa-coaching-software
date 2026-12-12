package com.projexa.coaching.whatsapp;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.*;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WhatsAppDispatchPolicyServiceTest {
    private final UUID tenant=UUID.randomUUID();
    private final JdbcTemplate db=mock(JdbcTemplate.class);
    private final WhatsAppCredentialCipher cipher=new WhatsAppCredentialCipher(Base64.getEncoder().encodeToString(new byte[32]));
    private final WhatsAppDispatchPolicyService service=new WhatsAppDispatchPolicyService(db,cipher,new ObjectMapper());

    private Map<String,Object> settings(){return settings("ACTIVE");}
    private Map<String,Object> settings(String tenantStatus){
        return Map.of("enabled",true,"connection_status","CONNECTED","tenant_status",tenantStatus);
    }
    private Map<String,Object> template(String status,int count){
        Map<String,String> mapping=new LinkedHashMap<>();
        for(int i=1;i<=count;i++)mapping.put("BODY_"+i,i==1?"name":"field"+i);
        return template(status,count,mapping);
    }
    private Map<String,Object> template(String status,int count,Map<String,String> mapping){
        String components=count==0?"[]":"[{\"type\":\"BODY\",\"text\":\""+placeholders(count)+"\"}]";
        String mappingJson;
        try{mappingJson=new ObjectMapper().writeValueAsString(mapping);}catch(Exception ex){throw new IllegalStateException(ex);}
        return Map.of("provider_status",status,"expected_variable_count",count,
            "components_json",components,"variable_mapping_json",mappingJson);
    }
    private String placeholders(int count){StringBuilder out=new StringBuilder();for(int i=1;i<=count;i++){if(i>1)out.append(' ');out.append("{{").append(i).append("}}");}return out.toString();}
    private Map<String,Object> consent(String status){Map<String,Object> row=new HashMap<>();row.put("consent_status",status);row.put("consented_at","2026-11-30T00:00:00Z");row.put("revoked_at",null);return row;}

    @Test void inactiveTenantIsDeniedBeforeTemplateOrConsentLookup(){
        when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(settings("SUSPENDED")));
        var decision=service.evaluate(tenant,"+919876543210","fee_reminder","en",Map.of("name","Asha"));
        assertFalse(decision.allowed());assertEquals("TENANT_INACTIVE",decision.reasonCode());
        verify(db,times(1)).queryForList(anyString(),any(Object[].class));
    }
    @Test void eligibleRequiresConnectedSettingsApprovedTemplateCompleteMappingAndConsent(){
        when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(settings()))
            .thenReturn(List.of(template("APPROVED",1))).thenReturn(List.of(consent("CONSENTED")));
        var decision=service.evaluate(tenant,"+919876543210","fee_reminder","en",Map.of("name","Asha"));
        assertTrue(decision.allowed());assertEquals("ELIGIBLE",decision.reasonCode());
    }
    @Test void repeatedComponentSlotsMayReuseOneLogicalParameter(){
        Map<String,String> mapping=Map.of("BODY_1","name","BODY_2","name");
        when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(settings()))
            .thenReturn(List.of(template("APPROVED",2,mapping))).thenReturn(List.of(consent("CONSENTED")));
        var decision=service.evaluate(tenant,"+919876543210","greeting","en",Map.of("name","Asha"));
        assertTrue(decision.allowed());assertEquals("ELIGIBLE",decision.reasonCode());
    }
    @Test void incompleteMappingIsDeniedBeforeConsentLookup(){
        when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(settings()))
            .thenReturn(List.of(template("APPROVED",1,Map.of())));
        var decision=service.evaluate(tenant,"+919876543210","fee_reminder","en",Map.of("name","Asha"));
        assertFalse(decision.allowed());assertEquals("TEMPLATE_MAPPING_INCOMPLETE",decision.reasonCode());
        verify(db,times(2)).queryForList(anyString(),any(Object[].class));
    }
    @Test void pendingTemplateAndRevokedConsentAreDenied(){
        when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(settings())).thenReturn(List.of(template("PENDING_SYNC",1)));
        var pending=service.evaluate(tenant,"+919876543210","fee_reminder","en",Map.of("name","Asha"));
        assertFalse(pending.allowed());assertEquals("TEMPLATE_NOT_APPROVED",pending.reasonCode());
        when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(settings())).thenReturn(List.of(template("APPROVED",1))).thenReturn(List.of(consent("REVOKED")));
        var revoked=service.evaluate(tenant,"+919876543210","fee_reminder","en",Map.of("name","Asha"));
        assertFalse(revoked.allowed());assertEquals("CONSENT_REVOKED",revoked.reasonCode());
    }
    @Test void missingConsentAndLogicalVariableMismatchAreDenied(){
        when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(settings())).thenReturn(List.of(template("APPROVED",2)));
        var mismatch=service.evaluate(tenant,"+919876543210","fee_reminder","en",Map.of("name","Asha"));
        assertEquals("VARIABLE_COUNT_MISMATCH",mismatch.reasonCode());
        when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(settings())).thenReturn(List.of(template("APPROVED",1))).thenReturn(List.of());
        var missing=service.evaluate(tenant,"+919876543210","fee_reminder","en",Map.of("name","Asha"));
        assertEquals("CONSENT_NOT_FOUND",missing.reasonCode());
    }
    @Test void consentFingerprintAndLookupRemainTenantScoped(){
        UUID otherTenant=UUID.randomUUID();
        when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(settings())).thenReturn(List.of(template("APPROVED",1))).thenReturn(List.of());
        var decision=service.evaluate(otherTenant,"+919876543210","fee_reminder","en",Map.of("name","Asha"));
        assertEquals("CONSENT_NOT_FOUND",decision.reasonCode());
        ArgumentCaptor<Object[]> args=ArgumentCaptor.forClass(Object[].class);
        verify(db,times(3)).queryForList(anyString(),args.capture());
        assertEquals(otherTenant,args.getAllValues().get(2)[0]);
        assertNotEquals(cipher.fingerprint(tenant,"+919876543210"),cipher.fingerprint(otherTenant,"+919876543210"));
    }
    @Test void invalidRecipientFailsBeforeDatabaseAccess(){
        var decision=service.evaluate(tenant,"not-a-number","fee_reminder","en",Map.of());
        assertEquals("INVALID_RECIPIENT",decision.reasonCode());verify(db,never()).queryForList(anyString(),any(Object[].class));
    }
}
