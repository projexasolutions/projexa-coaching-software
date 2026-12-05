package com.projexa.coaching.whatsapp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WhatsAppDispatchPreparationServiceTest {
    private static final String COMPONENTS = """
        [{"type":"HEADER","format":"TEXT","text":"Hi {{1}}"},
         {"type":"BODY","text":"Balance {{1}} due {{2}}"},
         {"type":"BUTTONS","buttons":[{"type":"URL","text":"Pay","url":"https://example.test/{{1}}"}]}]
        """;
    private static final Map<String,String> MAPPING = Map.of(
        "HEADER_1","student_name","BODY_1","balance","BODY_2","due_date","BUTTON_0_URL_1","payment_url");
    private static final Map<String,String> PARAMETERS = Map.of(
        "student_name","Narayan","balance","₹500","due_date","1 Dec","payment_url","https://pay.example.test/x");

    private final UUID tenant=UUID.randomUUID();
    private final ObjectMapper mapper=new ObjectMapper();
    private final WhatsAppCredentialCipher cipher=new WhatsAppCredentialCipher(Base64.getEncoder().encodeToString(new byte[32]));

    @Test void builderCreatesHeaderBodyAndUrlButtonParameters() {
        JsonNode result=new WhatsAppTemplatePayloadBuilder(mapper).build(COMPONENTS,MAPPING,PARAMETERS);
        assertEquals(3,result.size());
        assertEquals("HEADER",result.get(0).path("type").asText());
        assertEquals("Narayan",result.get(0).path("parameters").get(0).path("text").asText());
        assertEquals("BODY",result.get(1).path("type").asText());
        assertEquals("₹500",result.get(1).path("parameters").get(0).path("text").asText());
        assertEquals("1 Dec",result.get(1).path("parameters").get(1).path("text").asText());
        assertEquals("button",result.get(2).path("type").asText());
        assertEquals("url",result.get(2).path("sub_type").asText());
        assertEquals("0",result.get(2).path("index").asText());
        assertEquals("https://pay.example.test/x",result.get(2).path("parameters").get(0).path("text").asText());
    }

    @Test void builderRejectsIncompleteMappingAndParameterSet() {
        var builder=new WhatsAppTemplatePayloadBuilder(mapper);
        assertThrows(IllegalArgumentException.class,()->builder.build(COMPONENTS,Map.of("BODY_1","balance"),PARAMETERS));
        assertThrows(IllegalArgumentException.class,()->builder.build(COMPONENTS,MAPPING,Map.of("student_name","Narayan")));
    }

    @Test void preflightRejectsLegacyUnprotectedRecipientBeforeDatabaseAccess() throws Exception {
        JdbcTemplate db=mock(JdbcTemplate.class);
        var policy=mock(WhatsAppDispatchPolicyService.class);
        var service=new WhatsAppDispatchPreparationService(db,cipher,policy,mapper);
        var claim=new WhatsAppMessageClaimService.ClaimedMessage(UUID.randomUUID(),tenant,"+919876543210",null,null,
            "fee_reminder","en",cipher.encrypt(tenant,"{}"),digest("{}"),1,UUID.randomUUID());
        var result=service.prepare(claim);
        assertFalse(result.ready());assertEquals("LEGACY_RECIPIENT_NOT_PROTECTED",result.reasonCode());
        verifyNoInteractions(db,policy);
    }

    @Test void preflightRejectsParameterDigestMismatchBeforeDatabaseAccess() {
        JdbcTemplate db=mock(JdbcTemplate.class);
        var policy=mock(WhatsAppDispatchPolicyService.class);
        var service=new WhatsAppDispatchPreparationService(db,cipher,policy,mapper);
        String recipient="+919876543210",json="{\"name\":\"Narayan\"}";
        var claim=new WhatsAppMessageClaimService.ClaimedMessage(UUID.randomUUID(),tenant,null,
            cipher.fingerprint(tenant,recipient),cipher.encrypt(tenant,recipient),"fee_reminder","en",
            cipher.encrypt(tenant,json),"0".repeat(64),1,UUID.randomUUID());
        var result=service.prepare(claim);
        assertFalse(result.ready());assertEquals("PARAMETERS_DIGEST_MISMATCH",result.reasonCode());
        verifyNoInteractions(db,policy);
    }

    @Test void preflightDecryptsAndRevalidatesCurrentConsentAndMapping() throws Exception {
        JdbcTemplate db=mock(JdbcTemplate.class);
        var policy=new WhatsAppDispatchPolicyService(db,cipher,mapper);
        var service=new WhatsAppDispatchPreparationService(db,cipher,policy,mapper);
        String recipient="+919876543210";
        String parameterJson=mapper.writeValueAsString(new TreeMap<>(PARAMETERS));
        String digest=digest(parameterJson);
        String mappingJson=mapper.writeValueAsString(new TreeMap<>(MAPPING));
        String tokenCipher=cipher.encrypt(tenant,"access-token-test-value-1234567890");
        Map<String,Object> providerSettings=Map.of("phone_number_id","12345678901","graph_api_version","v27.0","access_token_ciphertext",tokenCipher);
        Map<String,Object> policySettings=Map.of("enabled",true,"connection_status","CONNECTED","tenant_status","ACTIVE");
        Map<String,Object> templatePolicy=Map.of("provider_status","APPROVED","expected_variable_count",4,
            "components_json",COMPONENTS,"variable_mapping_json",mappingJson);
        Map<String,Object> consent=new HashMap<>();consent.put("consent_status","CONSENTED");
        consent.put("consented_at","2026-11-30T00:00:00Z");consent.put("revoked_at",null);
        Map<String,Object> templatePayload=Map.of("components_json",COMPONENTS,"variable_mapping_json",mappingJson);

        when(db.queryForList(contains("phone_number_id,graph_api_version"),any(Object[].class))).thenReturn(List.of(providerSettings));
        when(db.queryForList(contains("select w.enabled,w.connection_status,t.status as tenant_status"),any(Object[].class))).thenReturn(List.of(policySettings));
        when(db.queryForList(contains("select provider_status,expected_variable_count"),any(Object[].class))).thenReturn(List.of(templatePolicy));
        when(db.queryForList(contains("select consent_status,consented_at,revoked_at"),any(Object[].class))).thenReturn(List.of(consent));
        when(db.queryForList(contains("select components_json::text as components_json,variable_mapping_json"),any(Object[].class))).thenReturn(List.of(templatePayload));

        var claim=new WhatsAppMessageClaimService.ClaimedMessage(UUID.randomUUID(),tenant,null,
            cipher.fingerprint(tenant,recipient),cipher.encrypt(tenant,recipient),"fee_reminder","en",
            cipher.encrypt(tenant,parameterJson),digest,1,UUID.randomUUID());
        var result=service.prepare(claim);
        assertTrue(result.ready(),result.reasonCode());
        assertEquals(tenant,result.prepared().tenantId());
        assertEquals(recipient,result.prepared().recipient());
        assertEquals("fee_reminder",result.prepared().templateName());
        assertEquals(3,result.prepared().components().size());
        assertEquals("Narayan",result.prepared().components().get(0).path("parameters").get(0).path("text").asText());
        verify(db,times(5)).queryForList(anyString(),any(Object[].class));
    }

    @Test void preflightStopsOnRevokedConsentBeforePayloadLookup() throws Exception {
        JdbcTemplate db=mock(JdbcTemplate.class);
        var policy=new WhatsAppDispatchPolicyService(db,cipher,mapper);
        var service=new WhatsAppDispatchPreparationService(db,cipher,policy,mapper);
        String recipient="+919876543210",parameterJson=mapper.writeValueAsString(new TreeMap<>(PARAMETERS));
        String mappingJson=mapper.writeValueAsString(new TreeMap<>(MAPPING));
        Map<String,Object> providerSettings=Map.of("phone_number_id","12345678901","graph_api_version","v27.0",
            "access_token_ciphertext",cipher.encrypt(tenant,"access-token-test-value-1234567890"));
        Map<String,Object> policySettings=Map.of("enabled",true,"connection_status","CONNECTED","tenant_status","ACTIVE");
        Map<String,Object> templatePolicy=Map.of("provider_status","APPROVED","expected_variable_count",4,
            "components_json",COMPONENTS,"variable_mapping_json",mappingJson);
        Map<String,Object> consent=new HashMap<>();consent.put("consent_status","REVOKED");
        consent.put("consented_at","2026-11-30T00:00:00Z");consent.put("revoked_at","2026-12-01T00:00:00Z");
        when(db.queryForList(contains("phone_number_id,graph_api_version"),any(Object[].class))).thenReturn(List.of(providerSettings));
        when(db.queryForList(contains("select w.enabled,w.connection_status,t.status as tenant_status"),any(Object[].class))).thenReturn(List.of(policySettings));
        when(db.queryForList(contains("select provider_status,expected_variable_count"),any(Object[].class))).thenReturn(List.of(templatePolicy));
        when(db.queryForList(contains("select consent_status,consented_at,revoked_at"),any(Object[].class))).thenReturn(List.of(consent));
        var claim=new WhatsAppMessageClaimService.ClaimedMessage(UUID.randomUUID(),tenant,null,
            cipher.fingerprint(tenant,recipient),cipher.encrypt(tenant,recipient),"fee_reminder","en",
            cipher.encrypt(tenant,parameterJson),digest(parameterJson),1,UUID.randomUUID());
        var result=service.prepare(claim);
        assertFalse(result.ready());assertEquals("CONSENT_REVOKED",result.reasonCode());
        verify(db,times(4)).queryForList(anyString(),any(Object[].class));
    }

    @Test void preparedDispatchDiagnosticTextRedactsTokenRecipientAndComponentPayload() throws Exception {
        String secretToken="super-secret-access-token";
        String recipient="+919876543210";
        JsonNode components=mapper.readTree(COMPONENTS);
        var prepared=new WhatsAppDispatchPreparationService.PreparedDispatch(UUID.randomUUID(),tenant,
            "12345678901","v27.0",secretToken,recipient,"fee_reminder","en",components);

        String diagnostic=prepared.toString();
        assertTrue(diagnostic.contains("[REDACTED]"));
        assertTrue(diagnostic.contains("componentCount=3"));
        assertFalse(diagnostic.contains(secretToken));
        assertFalse(diagnostic.contains(recipient));
        assertFalse(diagnostic.contains("Hi {{1}}"));
        assertFalse(diagnostic.contains("https://example.test"));
    }


    @Test void invoicePreflightRefreshesParametersBeforePolicyAndPayloadBuild() throws Exception {
        JdbcTemplate db=mock(JdbcTemplate.class);
        var policy=mock(WhatsAppDispatchPolicyService.class);
        var financePreflight=mock(FinanceInvoiceReminderPreflightService.class);
        var service=new WhatsAppDispatchPreparationService(db,cipher,policy,mapper,financePreflight);
        String recipient="+919876543210";
        String parameterJson=mapper.writeValueAsString(new TreeMap<>(PARAMETERS));
        String mappingJson=mapper.writeValueAsString(new TreeMap<>(MAPPING));
        String tokenCipher=cipher.encrypt(tenant,"access-token-test-value-1234567890");
        Map<String,Object> providerSettings=Map.of("phone_number_id","12345678901","graph_api_version","v27.0","access_token_ciphertext",tokenCipher);
        Map<String,Object> templatePayload=Map.of("components_json",COMPONENTS,"variable_mapping_json",mappingJson);
        Map<String,String> liveParameters=new TreeMap<>(PARAMETERS);
        liveParameters.put("balance","₹400");
        liveParameters.put("due_date","2026-12-02");
        liveParameters.put("student_name","Asha Patel");
        var invoiceClaim=new WhatsAppMessageClaimService.ClaimedMessage(UUID.randomUUID(),tenant,null,
            cipher.fingerprint(tenant,recipient),cipher.encrypt(tenant,recipient),"fee_reminder","en",
            cipher.encrypt(tenant,parameterJson),digest(parameterJson),1,UUID.randomUUID(),
            UUID.randomUUID(),"DUE",java.time.LocalDate.of(2026,12,2),0);
        when(financePreflight.revalidate(eq(invoiceClaim),eq(recipient),anyMap()))
            .thenReturn(new FinanceInvoiceReminderPreflightService.Result(true,"READY",liveParameters));
        when(db.queryForList(contains("phone_number_id,graph_api_version"),any(Object[].class))).thenReturn(List.of(providerSettings));
        when(db.queryForList(contains("select components_json::text as components_json,variable_mapping_json"),any(Object[].class)))
            .thenReturn(List.of(templatePayload));
        when(policy.evaluate(eq(tenant),eq(recipient),eq("fee_reminder"),eq("en"),eq(liveParameters)))
            .thenReturn(new WhatsAppDispatchPolicyService.PolicyDecision(true,"ELIGIBLE"));

        var result=service.prepare(invoiceClaim);
        assertTrue(result.ready(),result.reasonCode());
        assertEquals("₹400",result.prepared().components().get(1).path("parameters").get(0).path("text").asText());
        assertEquals("2026-12-02",result.prepared().components().get(1).path("parameters").get(1).path("text").asText());
        assertEquals("Asha Patel",result.prepared().components().get(0).path("parameters").get(0).path("text").asText());
        verify(financePreflight).revalidate(eq(invoiceClaim),eq(recipient),anyMap());
        verify(policy).evaluate(eq(tenant),eq(recipient),eq("fee_reminder"),eq("en"),eq(liveParameters));
    }

    private String digest(String json) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.getBytes(StandardCharsets.UTF_8)));
    }
}
