package com.projexa.coaching.whatsapp;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WhatsAppTemplateServiceTest {
    private final JdbcTemplate db=mock(JdbcTemplate.class);private final WhatsAppTemplateService service=new WhatsAppTemplateService(db);
    @Test void registrationDefaultsToPendingProviderSync(){
        UUID id=UUID.randomUUID();when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(Map.of(
            "id",id,"template_name","fee_reminder","template_language","en","category","UTILITY","expected_variable_count",2,"provider_status","PENDING_SYNC")));
        var result=service.register(UUID.randomUUID(),new WhatsAppTemplateService.TemplateRequest("fee_reminder","en","utility",2));
        assertEquals("PENDING_SYNC",result.get("provider_status"));assertEquals("UTILITY",result.get("category"));verify(db).update(anyString(),any(Object[].class));
    }
    @Test void invalidCategoryOrVariableCountIsRejectedBeforeDatabaseWrite(){
        assertThrows(IllegalArgumentException.class,()->service.register(UUID.randomUUID(),new WhatsAppTemplateService.TemplateRequest("fee_reminder","en","OTHER",1)));
        assertThrows(IllegalArgumentException.class,()->service.register(UUID.randomUUID(),new WhatsAppTemplateService.TemplateRequest("fee_reminder","en","UTILITY",21)));
        verify(db,never()).update(anyString(),any(Object[].class));
    }
}