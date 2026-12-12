package com.projexa.coaching.whatsapp;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.*;
import java.time.Instant;
import java.sql.Timestamp;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
class WhatsAppTemplateServiceTest {
 private final JdbcTemplate db=mock(JdbcTemplate.class);private final WhatsAppTemplateService service=new WhatsAppTemplateService(db);
 private WhatsAppTemplateService.SyncSnapshot snapshot(){return new WhatsAppTemplateService.SyncSnapshot("987654321","v23.0","ciphertext-fixture",true,"CONNECTED");}
 private void stubSync(List<Map<String,Object>> approved){
  Map<String,Object> settings=new HashMap<>();settings.put("business_account_id","987654321");settings.put("graph_api_version","v23.0");settings.put("access_token_ciphertext","ciphertext-fixture");settings.put("enabled",true);settings.put("connection_status","CONNECTED");
  when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(Map.of("status","ACTIVE")),List.of(settings),List.<Map<String,Object>>of(),approved);
 }
 @Test void registrationDefaultsToPendingProviderSync(){UUID id=UUID.randomUUID();when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(Map.of("id",id,"template_name","fee_reminder","template_language","en","category","UTILITY","expected_variable_count",2,"provider_status","PENDING_SYNC")));var result=service.register(UUID.randomUUID(),new WhatsAppTemplateService.TemplateRequest("fee_reminder","en","utility",2));assertEquals("PENDING_SYNC",result.get("provider_status"));assertEquals("UTILITY",result.get("category"));verify(db).update(anyString(),any(Object[].class));}
 @Test void invalidCategoryOrVariableCountIsRejectedBeforeDatabaseWrite(){assertThrows(IllegalArgumentException.class,()->service.register(UUID.randomUUID(),new WhatsAppTemplateService.TemplateRequest("fee_reminder","en","OTHER",1)));assertThrows(IllegalArgumentException.class,()->service.register(UUID.randomUUID(),new WhatsAppTemplateService.TemplateRequest("fee_reminder","en","UTILITY",21)));verify(db,never()).update(anyString(),any(Object[].class));}
 @Test void providerSyncUpsertsApprovedMetadataForTenant(){UUID tenant=UUID.randomUUID();stubSync(List.of());var providerTemplate=new MetaWhatsAppCloudApi.ProviderTemplate("meta_123","fee_reminder","en","UTILITY","APPROVED",2,"[{\"type\":\"BODY\",\"text\":\"Balance {{1}} due {{2}}\"}]");var summary=service.syncFromProvider(tenant,List.of(providerTemplate),snapshot());assertEquals(1,summary.synced());assertEquals(0,summary.skipped());ArgumentCaptor<Object[]> args=ArgumentCaptor.forClass(Object[].class);verify(db).update(anyString(),args.capture());assertEquals(tenant,args.getValue()[0]);assertEquals("fee_reminder",args.getValue()[1]);assertEquals("APPROVED",args.getValue()[5]);assertEquals("meta_123",args.getValue()[6]);}
 @Test void unknownProviderStatusRemainsPendingAndInvalidTemplatesAreSkipped(){UUID tenant=UUID.randomUUID();stubSync(List.of());var unknown=new MetaWhatsAppCloudApi.ProviderTemplate("meta_1","unknown_status","en","UTILITY","NEW_PROVIDER_STATUS",1,"[{\"type\":\"BODY\",\"text\":\"{{1}}\"}]");var tooMany=new MetaWhatsAppCloudApi.ProviderTemplate("meta_2","too_many","en","UTILITY","APPROVED",21,"[]");var duplicate=new MetaWhatsAppCloudApi.ProviderTemplate("meta_3","unknown_status","en","UTILITY","APPROVED",1,"[{\"type\":\"BODY\",\"text\":\"{{1}}\"}]");var summary=service.syncFromProvider(tenant,List.of(unknown,tooMany,duplicate),snapshot());assertEquals(1,summary.synced());assertEquals(2,summary.skipped());ArgumentCaptor<Object[]> args=ArgumentCaptor.forClass(Object[].class);verify(db).update(anyString(),args.capture());assertEquals("PENDING_SYNC",args.getValue()[5]);assertNotNull(args.getValue()[8]);}

 @Test void missingPreviouslyApprovedTemplateIsPausedAfterCompleteProviderSync(){UUID tenant=UUID.randomUUID(),id=UUID.randomUUID();stubSync(List.of(Map.of("id",id,"template_name","fee_reminder","template_language","en")));var summary=service.syncFromProvider(tenant,List.of(),snapshot());assertEquals(0,summary.synced());ArgumentCaptor<Object[]> args=ArgumentCaptor.forClass(Object[].class);verify(db).update(contains("set provider_status='PAUSED'"),args.capture());assertEquals(tenant,args.getValue()[2]);assertEquals(id,args.getValue()[3]);assertTrue(String.valueOf(args.getValue()[1]).contains("latest complete provider sync"));}
 @Test void invalidProviderComponentsPausePreviouslyApprovedTemplate(){UUID tenant=UUID.randomUUID(),id=UUID.randomUUID();stubSync(List.of(Map.of("id",id,"template_name","fee_reminder","template_language","en")));var invalid=new MetaWhatsAppCloudApi.ProviderTemplate("meta_1","fee_reminder","en","UTILITY","APPROVED",2,"{}");var summary=service.syncFromProvider(tenant,List.of(invalid),snapshot());assertEquals(1,summary.skipped());verify(db).update(contains("set provider_status='PAUSED'"),any(Object[].class));}

 @Test void emptyProviderComponentsPausePreviouslyApprovedTemplate(){UUID tenant=UUID.randomUUID(),id=UUID.randomUUID();stubSync(List.of(Map.of("id",id,"template_name","fee_reminder","template_language","en")));var invalid=new MetaWhatsAppCloudApi.ProviderTemplate("meta_empty","fee_reminder","en","UTILITY","APPROVED",0,"[]");var summary=service.syncFromProvider(tenant,List.of(invalid),snapshot());assertEquals(0,summary.synced());assertEquals(1,summary.skipped());verify(db).update(contains("set provider_status='PAUSED'"),any(Object[].class));}
 @Test void providerVariableCountMustMatchComponentSlots(){UUID tenant=UUID.randomUUID(),id=UUID.randomUUID();stubSync(List.of(Map.of("id",id,"template_name","fee_reminder","template_language","en")));var invalid=new MetaWhatsAppCloudApi.ProviderTemplate("meta_mismatch","fee_reminder","en","UTILITY","APPROVED",0,"[{\"type\":\"BODY\",\"text\":\"{{1}}\"}]");var summary=service.syncFromProvider(tenant,List.of(invalid),snapshot());assertEquals(0,summary.synced());assertEquals(1,summary.skipped());verify(db).update(contains("set provider_status='PAUSED'"),any(Object[].class));}
 @Test void inactiveTenantCannotApplyProviderResults(){UUID tenant=UUID.randomUUID();when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(Map.of("status","SUSPENDED")));assertThrows(IllegalStateException.class,()->service.syncFromProvider(tenant,List.of(),snapshot()));verify(db,never()).update(anyString(),any(Object[].class));}
 @Test void changedSettingsCannotApplyStaleProviderResults(){UUID tenant=UUID.randomUUID();when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(Map.of("status","ACTIVE")),List.of(Map.of("business_account_id","changed-account","graph_api_version","v23.0","access_token_ciphertext","ciphertext-fixture","enabled",false,"connection_status","NOT_TESTED")));assertThrows(IllegalStateException.class,()->service.syncFromProvider(tenant,List.of(),snapshot()));verify(db,never()).update(anyString(),any(Object[].class));}
 @Test void providerSyncPersistsMetaLastUpdatedTimeForMonotonicWebhookOrdering(){
  UUID tenant=UUID.randomUUID();stubSync(List.of());Instant updated=Instant.parse("2026-12-02T10:00:00Z");
  var providerTemplate=new MetaWhatsAppCloudApi.ProviderTemplate("meta_123","fee_reminder","en","UTILITY","APPROVED",0,
      "[{\"type\":\"BODY\",\"text\":\"Fee reminder\"}]",updated);
  service.syncFromProvider(tenant,List.of(providerTemplate),snapshot());
  ArgumentCaptor<Object[]> args=ArgumentCaptor.forClass(Object[].class);
  verify(db).update(contains("provider_status_event_at"),args.capture());
  assertEquals(Timestamp.from(updated),args.getValue()[9]);
 }

}