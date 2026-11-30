package com.projexa.coaching.whatsapp;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
class WhatsAppTemplateServiceTest {
 private final JdbcTemplate db=mock(JdbcTemplate.class);private final WhatsAppTemplateService service=new WhatsAppTemplateService(db);
 @Test void registrationDefaultsToPendingProviderSync(){UUID id=UUID.randomUUID();when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(Map.of("id",id,"template_name","fee_reminder","template_language","en","category","UTILITY","expected_variable_count",2,"provider_status","PENDING_SYNC")));var result=service.register(UUID.randomUUID(),new WhatsAppTemplateService.TemplateRequest("fee_reminder","en","utility",2));assertEquals("PENDING_SYNC",result.get("provider_status"));assertEquals("UTILITY",result.get("category"));verify(db).update(anyString(),any(Object[].class));}
 @Test void invalidCategoryOrVariableCountIsRejectedBeforeDatabaseWrite(){assertThrows(IllegalArgumentException.class,()->service.register(UUID.randomUUID(),new WhatsAppTemplateService.TemplateRequest("fee_reminder","en","OTHER",1)));assertThrows(IllegalArgumentException.class,()->service.register(UUID.randomUUID(),new WhatsAppTemplateService.TemplateRequest("fee_reminder","en","UTILITY",21)));verify(db,never()).update(anyString(),any(Object[].class));}
 @Test void providerSyncUpsertsApprovedMetadataForTenant(){UUID tenant=UUID.randomUUID();var providerTemplate=new MetaWhatsAppCloudApi.ProviderTemplate("meta_123","fee_reminder","en","UTILITY","APPROVED",2,"[]");var summary=service.syncFromProvider(tenant,List.of(providerTemplate));assertEquals(1,summary.synced());assertEquals(0,summary.skipped());ArgumentCaptor<Object[]> args=ArgumentCaptor.forClass(Object[].class);verify(db).update(anyString(),args.capture());assertEquals(tenant,args.getValue()[0]);assertEquals("fee_reminder",args.getValue()[1]);assertEquals("APPROVED",args.getValue()[5]);assertEquals("meta_123",args.getValue()[6]);}
 @Test void unknownProviderStatusRemainsPendingAndInvalidTemplatesAreSkipped(){UUID tenant=UUID.randomUUID();var unknown=new MetaWhatsAppCloudApi.ProviderTemplate("meta_1","unknown_status","en","UTILITY","NEW_PROVIDER_STATUS",1,"[]");var tooMany=new MetaWhatsAppCloudApi.ProviderTemplate("meta_2","too_many","en","UTILITY","APPROVED",21,"[]");var duplicate=new MetaWhatsAppCloudApi.ProviderTemplate("meta_3","unknown_status","en","UTILITY","APPROVED",1,"[]");var summary=service.syncFromProvider(tenant,List.of(unknown,tooMany,duplicate));assertEquals(1,summary.synced());assertEquals(2,summary.skipped());ArgumentCaptor<Object[]> args=ArgumentCaptor.forClass(Object[].class);verify(db).update(anyString(),args.capture());assertEquals("PENDING_SYNC",args.getValue()[5]);assertNotNull(args.getValue()[8]);}
}
