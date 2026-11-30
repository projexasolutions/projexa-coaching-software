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

    private Map<String,Object> existing(UUID id, String recipient, String template, String language,
                                       String parameters, String status) {
        return Map.of("id", id, "recipient_e164", recipient, "template_name", template,
            "template_language", language, "parameters", parameters, "status", status);
    }

    private void readyWithExisting(Map<String,Object> row) {
        when(db.queryForMap(anyString(), any(Object[].class)))
            .thenReturn(Map.of("enabled", true, "connection_status", "CONNECTED"), row);
    }

    private WhatsAppMessageQueueService.EnqueueRequest request(Map<String,String> parameters) {
        return new WhatsAppMessageQueueService.EnqueueRequest("+919876543210", "fee_reminder", "en",
            parameters, "idem-key-001");
    }

    @Test
    void insertsTenantScopedMessageInFailClosedPolicyState() {
        UUID id = UUID.randomUUID();
        readyWithExisting(existing(id, "+919876543210", "fee_reminder", "en", "{\"name\":\"Asha\"}", "PENDING_POLICY"));
        when(db.update(anyString(), any(Object[].class))).thenReturn(1);

        var result = service.enqueue(tenant, request(Map.of("name", "Asha")));

        assertEquals(id, result.messageId());
        assertEquals("PENDING_POLICY", result.status());
        assertFalse(result.idempotent());
        verify(db).update(anyString(), any(Object[].class));
    }

    @Test
    void sameIdempotencyKeyAndPayloadReturnsExistingRecord() {
        UUID id = UUID.randomUUID();
        readyWithExisting(existing(id, "+919876543210", "fee_reminder", "en", "{\"name\":\"Asha\"}", "PENDING_POLICY"));
        when(db.update(anyString(), any(Object[].class))).thenReturn(0);

        var result = service.enqueue(tenant, request(Map.of("name", "Asha")));

        assertEquals(id, result.messageId());
        assertTrue(result.idempotent());
        assertEquals("PENDING_POLICY", result.status());
    }

    @Test
    void reusedIdempotencyKeyWithDifferentPayloadIsRejected() {
        readyWithExisting(existing(UUID.randomUUID(), "+919876543210", "fee_reminder", "en", "{\"name\":\"Old\"}", "PENDING_POLICY"));
        when(db.update(anyString(), any(Object[].class))).thenReturn(0);

        assertThrows(IllegalArgumentException.class, () -> service.enqueue(tenant, request(Map.of("name", "New"))));
    }

    @Test
    void disabledOrUnconnectedTenantCannotEnqueue() {
        when(db.queryForMap(anyString(), any(Object[].class)))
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
