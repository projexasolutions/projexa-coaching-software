package com.projexa.coaching.whatsapp;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WhatsAppMessageQueueServiceTest {
    private final UUID tenant = UUID.randomUUID();
    private final JdbcTemplate db = mock(JdbcTemplate.class);
    private final WhatsAppCredentialCipher cipher = new WhatsAppCredentialCipher(Base64.getEncoder().encodeToString(new byte[32]));
    private final WhatsAppMessageQueueService service = new WhatsAppMessageQueueService(db, new ObjectMapper(), cipher);

    private Map<String,Object> existing(UUID id, String recipient, String template, String language,
                                       String digest, String status) {
        return Map.of("id", id, "recipient_e164", recipient, "template_name", template,
            "template_language", language, "parameters_digest", digest, "status", status);
    }

    private void readyWithExisting(Map<String,Object> row) {
        when(db.queryForMap(anyString(), any(Object[].class)))
            .thenReturn(Map.of("enabled", true, "connection_status", "CONNECTED"), row);
    }

    private WhatsAppMessageQueueService.EnqueueRequest request(Map<String,String> parameters) {
        return new WhatsAppMessageQueueService.EnqueueRequest("+919876543210", "fee_reminder", "en",
            parameters, "idem-key-001");
    }

    private String digest(String json) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void insertsTenantScopedMessageAndEncryptsParameterPayload() throws Exception {
        UUID id = UUID.randomUUID();
        String json = "{\"name\":\"Asha\"}";
        readyWithExisting(existing(id, "+919876543210", "fee_reminder", "en", digest(json), "PENDING_POLICY"));
        when(db.update(anyString(), any(Object[].class))).thenReturn(1);

        var result = service.enqueue(tenant, request(Map.of("name", "Asha")));

        assertEquals(id, result.messageId());
        assertEquals("PENDING_POLICY", result.status());
        assertFalse(result.idempotent());
        ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
        verify(db).update(anyString(), args.capture());
        assertNotEquals(json, args.getValue()[4]);
        assertEquals(json, cipher.decrypt(tenant, String.valueOf(args.getValue()[4])));
        assertEquals(digest(json), args.getValue()[5]);
    }

    @Test
    void sameIdempotencyKeyAndPayloadReturnsExistingRecord() throws Exception {
        UUID id = UUID.randomUUID();
        readyWithExisting(existing(id, "+919876543210", "fee_reminder", "en", digest("{\"name\":\"Asha\"}"), "PENDING_POLICY"));
        when(db.update(anyString(), any(Object[].class))).thenReturn(0);

        var result = service.enqueue(tenant, request(Map.of("name", "Asha")));

        assertEquals(id, result.messageId());
        assertTrue(result.idempotent());
        assertEquals("PENDING_POLICY", result.status());
    }

    @Test
    void reusedIdempotencyKeyWithDifferentPayloadIsRejected() throws Exception {
        readyWithExisting(existing(UUID.randomUUID(), "+919876543210", "fee_reminder", "en", digest("{\"name\":\"Old\"}"), "PENDING_POLICY"));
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
