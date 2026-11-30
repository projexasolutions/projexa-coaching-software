package com.projexa.coaching.whatsapp;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.*;
import java.util.Base64;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WhatsAppDispatchPolicyServiceTest {
    private final UUID tenant=UUID.randomUUID();private final JdbcTemplate db=mock(JdbcTemplate.class);
    private final WhatsAppCredentialCipher cipher=new WhatsAppCredentialCipher(Base64.getEncoder().encodeToString(new byte[32]));
    private final WhatsAppDispatchPolicyService service=new WhatsAppDispatchPolicyService(db,cipher);
    private Map<String,Object> settings(){return Map.of("enabled",true,"connection_status","CONNECTED");}
    private Map<String,Object> template(String status,int count){return Map.of("provider_status",status,"expected_variable_count",count);}
    private Map<String,Object> consent(String status){Map<String,Object> row=new HashMap<>();row.put("consent_status",status);row.put("consented_at","2026-11-30T00:00:00Z");row.put("revoked_at",null);return row;}
    @Test void eligibleRequiresConnectedSettingsApprovedTemplateMatchingVariablesAndConsent(){
        when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(settings())).thenReturn(List.of(template("APPROVED",1))).thenReturn(List.of(consent("CONSENTED")));
        var decision=service.evaluate(tenant,"+919876543210","fee_reminder","en",Map.of("name","Asha"));assertTrue(decision.allowed());assertEquals("ELIGIBLE",decision.reasonCode());
    }
    @Test void pendingTemplateAndRevokedConsentAreDenied(){
        when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(settings())).thenReturn(List.of(template("PENDING_SYNC",1)));
        var pending=service.evaluate(tenant,"+919876543210","fee_reminder","en",Map.of("name","Asha"));assertFalse(pending.allowed());assertEquals("TEMPLATE_NOT_APPROVED",pending.reasonCode());
        when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(settings())).thenReturn(List.of(template("APPROVED",1))).thenReturn(List.of(consent("REVOKED")));
        var revoked=service.evaluate(tenant,"+919876543210","fee_reminder","en",Map.of("name","Asha"));assertFalse(revoked.allowed());assertEquals("CONSENT_REVOKED",revoked.reasonCode());
    }
    @Test void missingConsentAndVariableMismatchAreDenied(){
        when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(settings())).thenReturn(List.of(template("APPROVED",2))).thenReturn(List.of(consent("CONSENTED")));
        var mismatch=service.evaluate(tenant,"+919876543210","fee_reminder","en",Map.of("name","Asha"));assertEquals("VARIABLE_COUNT_MISMATCH",mismatch.reasonCode());
        when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(settings())).thenReturn(List.of(template("APPROVED",1))).thenReturn(List.of());
        var missing=service.evaluate(tenant,"+919876543210","fee_reminder","en",Map.of("name","Asha"));assertEquals("CONSENT_NOT_FOUND",missing.reasonCode());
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
        var decision=service.evaluate(tenant,"not-a-number","fee_reminder","en",Map.of());assertEquals("INVALID_RECIPIENT",decision.reasonCode());verify(db,never()).queryForList(anyString(),any(Object[].class));
    }
}

## M3a verification — CI #597 (2026-11-30)

- **Passed:** [GitHub Actions #597](https://github.com/projexasolutions/projexa-coaching-software/actions/runs/46452532978), static source/migration checks, API Maven/PostgreSQL 17 tests and frontend build.
- **API:** 180 tests, 0 failures, 0 errors. Consent service (3), template service (2), dispatch-policy gate (5), cipher (3) and queue (5) passed.
- **Migration:** V45 applied on fresh PostgreSQL; migration test now asserts version 45, template/consent/event tables and separate template/consent permissions.
- **CI corrections:** intermediate runs exposed a timestamp accessor typo, test assertion/index mistakes, a missing captor import and a migration test hard-coded at V44. Each was corrected; only #597 is counted as the final passing verification.
- **Limitations:** no live Meta template sync, approved-template data, dispatch worker, inbound webhook, self-service identity matching or outbound delivery. Policy evaluation remains a scaffold and is not called by any sender.
