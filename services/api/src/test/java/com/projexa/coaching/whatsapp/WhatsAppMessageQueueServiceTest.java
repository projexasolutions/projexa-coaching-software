package com.projexa.coaching.whatsapp;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WhatsAppMessageQueueServiceTest {
    private final UUID tenant = UUID.randomUUID();
    private final JdbcTemplate db = mock(JdbcTemplate.class);
    private final WhatsAppMessageQueueService service = new WhatsAppMessageQueueService(db, new ObjectMapper());
    private static final String SETTINGS_SQL = "select enabled,connection_status from tenant_whatsapp_settings where tenant_id=?";
    private static final String LOOKUP_SQL = "select id,recipient_e164,template_name,template_language,parameters::text as parameters\nfrom whatsapp_messages where tenant_id=? and idempotency_key=?";

    private void connected() {
        when(db.queryForMap(eq(SETTINGS_SQL), any(Object[].class)))
            .thenReturn(Map.of("enabled", true, "connection_status", "CONNECTED"));
    }

    private Map<String,Object> existing(UUID id, String recipient, String template, String language,
                                       String parameters, String status) {
        return Map.of("id", id, "recipient_e164", recipient, "template_name", template,
            "template_language", language, "parameters", parameters, "status", status);
    }

    private WhatsAppMessageQueueService.EnqueueRequest request(Map<String,String> parameters) {
        return new WhatsAppMessageQueueService.EnqueueRequest("+919876543210", "fee_reminder", "en",
            parameters, "idem-key-001");
    }

    @Test
    void insertsTenantScopedMessageInFailClosedPolicyState() {
        connected();
        UUID id = UUID.randomUUID();
        when(db.update(anyString(), any(Object[].class))).thenReturn(1);
        when(db.queryForMap(eq(LOOKUP_SQL), any(Object[].class)))
            .thenReturn(existing(id, "+919876543210", "fee_reminder", "en", "{\"name\":\"Asha\"}", "PENDING_POLICY"));

        var result = service.enqueue(tenant, request(Map.of("name", "Asha")));

        assertEquals(id, result.messageId());
        assertEquals("PENDING_POLICY", result.status());
        assertFalse(result.idempotent());
        verify(db).update(anyString(), any(Object[].class));
    }

    @Test
    void sameIdempotencyKeyAndPayloadReturnsExistingRecord() {
        connected();
        UUID id = UUID.randomUUID();
        when(db.update(anyString(), any(Object[].class))).thenReturn(0);
        when(db.queryForMap(eq(LOOKUP_SQL), any(Object[].class)))
            .thenReturn(existing(id, "+919876543210", "fee_reminder", "en", "{\"name\":\"Asha\"}", "PENDING_POLICY"));

        var result = service.enqueue(tenant, request(Map.of("name", "Asha")));

        assertEquals(id, result.messageId());
        assertTrue(result.idempotent());
        assertEquals("PENDING_POLICY", result.status());
    }

    @Test
    void reusedIdempotencyKeyWithDifferentPayloadIsRejected() {
        connected();
        when(db.update(anyString(), any(Object[].class))).thenReturn(0);
        when(db.queryForMap(eq(LOOKUP_SQL), any(Object[].class)))
            .thenReturn(existing(UUID.randomUUID(), "+919876543210", "fee_reminder", "en", "{\"name\":\"Old\"}", "PENDING_POLICY"));

        assertThrows(IllegalArgumentException.class, () -> service.enqueue(tenant, request(Map.of("name", "New"))));
    }

    @Test
    void disabledOrUnconnectedTenantCannotEnqueue() {
        when(db.queryForMap(eq(SETTINGS_SQL), any(Object[].class)))
            .thenReturn(Map.of("enabled", false, "connection_status", "CONNECTED"));
        assertThrows(IllegalArgumentException.class, () -> service.enqueue(tenant, request(Map.of())));
        verify(db, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void invalidRecipientOrOversizedParameterMapIsRejectedBeforeDatabaseAccess() {
        var invalidRecipient = new WhatsAppMessageQueueService.EnqueueRequest("12345", "fee_reminder", "en", Map.of(), "idem-key-001");
        assertThrows(IllegalArgumentException.class, () -> service.enqueue(tenant, invalidRecipient));
        Map<String,String> tooMany = new HashMap<>();
        for (int i=0;i<21;i++) tooMany.put("v"+i, "value");
        assertThrows(IllegalArgumentException.class, () -> service.enqueue(tenant, request(tooMany)));
        verify(db, never()).queryForMap(anyString(), any(Object[].class));
    }
}
