package com.projexa.coaching.whatsapp;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.*;
import java.util.Base64;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
class WhatsAppTemplateSyncServiceTest {
 private final UUID tenant=UUID.randomUUID();private final JdbcTemplate db=mock(JdbcTemplate.class);private final MetaWhatsAppCloudApi provider=mock(MetaWhatsAppCloudApi.class);private final WhatsAppTemplateService templates=mock(WhatsAppTemplateService.class);private final WhatsAppCredentialCipher cipher=new WhatsAppCredentialCipher(Base64.getEncoder().encodeToString(new byte[32]));private final WhatsAppTemplateSyncService service=new WhatsAppTemplateSyncService(db,cipher,provider,templates);
 private Map<String,Object> settings(boolean enabled){Map<String,Object> row=new HashMap<>();row.put("business_account_id","987654321");row.put("graph_api_version","v23.0");row.put("access_token_ciphertext",cipher.encrypt(tenant,"test-token-long-enough-for-sync"));row.put("enabled",enabled);row.put("connection_status","CONNECTED");return row;}
 @Test void synchronizationUsesTenantBoundTokenAndUpsertsProviderResults(){when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(settings(true)));var providerTemplate=new MetaWhatsAppCloudApi.ProviderTemplate("meta_1","fee_reminder","en","UTILITY","APPROVED",2,"[]");when(provider.listTemplates("987654321","test-token-long-enough-for-sync","v23.0")).thenReturn(MetaWhatsAppCloudApi.TemplateSyncResult.success(List.of(providerTemplate)));var summary=new WhatsAppTemplateService.SyncSummary(1,0,"2026-11-30T00:00:00Z");when(templates.syncFromProvider(tenant,List.of(providerTemplate))).thenReturn(summary);assertEquals(summary,service.synchronize(tenant));verify(provider).listTemplates("987654321","test-token-long-enough-for-sync","v23.0");verify(templates).syncFromProvider(tenant,List.of(providerTemplate));}
 @Test void disabledTenantCannotSynchronizeAndProviderFailureDoesNotWriteTemplates(){when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(settings(false)));assertThrows(IllegalArgumentException.class,()->service.synchronize(tenant));verifyNoInteractions(provider,templates);when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(settings(true)));when(provider.listTemplates(anyString(),anyString(),anyString())).thenReturn(MetaWhatsAppCloudApi.TemplateSyncResult.failure("Meta rejected template sync."));assertThrows(IllegalStateException.class,()->service.synchronize(tenant));verify(templates,never()).syncFromProvider(any(),anyList());}
 @Test void inactiveOrMissingTenantCannotSynchronize(){when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of());assertThrows(IllegalArgumentException.class,()->service.synchronize(tenant));verify(db).queryForList(contains("join tenants t on t.id=s.tenant_id and t.status='ACTIVE'"),any(Object[].class));verifyNoInteractions(provider,templates);}

}
