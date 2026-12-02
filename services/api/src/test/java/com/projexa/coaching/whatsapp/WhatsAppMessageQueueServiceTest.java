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

    private Map<String,Object> existingProtected(UUID id, String recipient, String template, String language,
                                       String digest, String status) {
        Map<String,Object> row=new HashMap<>();
        row.put("id",id);row.put("recipient_e164",null);row.put("recipient_hash",cipher.fingerprint(tenant,recipient));
        row.put("recipient_ciphertext",cipher.encrypt(tenant,recipient));row.put("template_name",template);
        row.put("template_language",language);row.put("parameters_digest",digest);row.put("status",status);
        row.put("recipient_owner_type","PAYLOAD_PATH");row.put("recipient_student_id",null);row.put("recipient_parent_id",null);
        row.put("assignment_id",null);row.put("assignment_batch_id",null);row.put("assignment_due_at",null);
        return row;
    }
    private Map<String,Object> existingLegacy(UUID id, String recipient, String template, String language,
                                       String digest, String status) {
        Map<String,Object> row=new HashMap<>();
        row.put("id",id);row.put("recipient_e164",recipient);row.put("recipient_hash",null);
        row.put("recipient_ciphertext",null);row.put("template_name",template);row.put("template_language",language);
        row.put("parameters_digest",digest);row.put("status",status);
        row.put("recipient_owner_type","LEGACY_UNVERIFIED");row.put("recipient_student_id",null);row.put("recipient_parent_id",null);
        return row;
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
    void insertsTenantScopedMessageAndEncryptsRecipientAndParameterPayloads() throws Exception {
        UUID id = UUID.randomUUID();
        String json = "{\"name\":\"Asha\"}";
        readyWithExisting(existingProtected(id, "+919876543210", "fee_reminder", "en", digest(json), "PENDING_POLICY"));
        when(db.update(anyString(), any(Object[].class))).thenReturn(1);

        var result = service.enqueue(tenant, request(Map.of("name", "Asha")));

        assertEquals(id, result.messageId());
        assertEquals("PENDING_POLICY", result.status());
        assertFalse(result.idempotent());
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
        verify(db).update(sql.capture(), args.capture());
        assertTrue(sql.getValue().contains("values(?,null,?"));
        assertEquals(cipher.fingerprint(tenant,"+919876543210"),args.getValue()[1]);
        assertEquals("+919876543210",cipher.decrypt(tenant,String.valueOf(args.getValue()[2])));
        assertNotEquals(json,args.getValue()[5]);
        assertEquals(json,cipher.decrypt(tenant,String.valueOf(args.getValue()[5])));
        assertEquals(digest(json),args.getValue()[6]);
        assertEquals("idem-key-001",args.getValue()[7]);
    }

    @Test
    void sameIdempotencyKeyAndPayloadReturnsExistingProtectedRecord() throws Exception {
        UUID id = UUID.randomUUID();
        readyWithExisting(existingProtected(id, "+919876543210", "fee_reminder", "en", digest("{\"name\":\"Asha\"}"), "PENDING_POLICY"));
        when(db.update(anyString(), any(Object[].class))).thenReturn(0);

        var result = service.enqueue(tenant, request(Map.of("name", "Asha")));

        assertEquals(id, result.messageId());
        assertTrue(result.idempotent());
        assertEquals("PENDING_POLICY", result.status());
    }

    @Test
    void legacyPlaintextRecipientRecordIsNotReusedWithoutVerifiedOwnerMetadata() throws Exception {
        UUID id=UUID.randomUUID();
        readyWithExisting(existingLegacy(id,"+919876543210","fee_reminder","en",digest("{\"name\":\"Asha\"}"),"PENDING_POLICY"));
        when(db.update(anyString(),any(Object[].class))).thenReturn(0);
        assertThrows(IllegalArgumentException.class,()->service.enqueue(tenant,request(Map.of("name","Asha"))));
    }

    @Test
    void reusedIdempotencyKeyWithDifferentPayloadIsRejected() throws Exception {
        readyWithExisting(existingProtected(UUID.randomUUID(), "+919876543210", "fee_reminder", "en", digest("{\"name\":\"Old\"}"), "PENDING_POLICY"));
        when(db.update(anyString(), any(Object[].class))).thenReturn(0);

        assertThrows(IllegalArgumentException.class, () -> service.enqueue(tenant, request(Map.of("name", "New"))));
    }

    @Test
    void invoiceReminderMetadataIsStoredAlongsideProtectedMessagePayload() throws Exception {
        UUID id=UUID.randomUUID(), invoice=UUID.randomUUID();
        String json="{}";
        readyWithExisting(existingProtected(id,"+919876543210","fee_reminder","en",digest(json),"PENDING_POLICY"));
        when(db.update(anyString(),any(Object[].class))).thenReturn(1);
        var request=new WhatsAppMessageQueueService.EnqueueRequest("+919876543210","fee_reminder","en",Map.of(),
            "idem-key-001",invoice,"OVERDUE",java.time.LocalDate.of(2026,12,1),3);
        service.enqueue(tenant,request);
        ArgumentCaptor<Object[]> args=ArgumentCaptor.forClass(Object[].class);
        verify(db).update(anyString(),args.capture());
        assertEquals(invoice,args.getValue()[8]);
        assertEquals("OVERDUE",args.getValue()[9]);
        assertEquals(java.time.LocalDate.of(2026,12,1),args.getValue()[10]);
        assertEquals(3,args.getValue()[11]);
        assertEquals("PAYLOAD_PATH",args.getValue()[12]);
        assertNull(args.getValue()[13]);
        assertNull(args.getValue()[14]);
    }

    @Test
    void recipientOwnerMetadataIsPersistedAndIncludedInIdempotency() throws Exception {
        UUID id=UUID.randomUUID(),student=UUID.randomUUID();
        String json="{}";
        Map<String,Object> existing=existingProtected(id,"+919876543210","fee_reminder","en",digest(json),"PENDING_POLICY");
        existing.put("recipient_owner_type","STUDENT");
        existing.put("recipient_student_id",student);
        readyWithExisting(existing);
        when(db.update(anyString(),any(Object[].class))).thenReturn(1);
        var request=new WhatsAppMessageQueueService.EnqueueRequest("+919876543210","fee_reminder","en",Map.of(),
            "idem-owner-001",null,null,null,null,"STUDENT",student,null);
        service.enqueue(tenant,request);
        ArgumentCaptor<Object[]> args=ArgumentCaptor.forClass(Object[].class);
        verify(db).update(anyString(),args.capture());
        assertEquals("STUDENT",args.getValue()[12]);
        assertEquals(student,args.getValue()[13]);
        assertNull(args.getValue()[14]);
    }

    @Test
    void invalidRecipientOwnerMetadataIsRejectedBeforeDatabaseAccess() {
        var invalid=new WhatsAppMessageQueueService.EnqueueRequest("+919876543210","fee_reminder","en",Map.of(),
            "idem-owner-002",null,null,null,null,"PRIMARY_GUARDIAN",UUID.randomUUID(),null);
        assertThrows(IllegalArgumentException.class,()->service.enqueue(tenant,invalid));
        verify(db,never()).queryForMap(anyString(),any(Object[].class));
    }

    @Test
    void incompleteOrInvalidInvoiceReminderMetadataIsRejectedBeforeDatabaseAccess() {
        var incomplete=new WhatsAppMessageQueueService.EnqueueRequest("+919876543210","fee_reminder","en",Map.of(),
            "idem-key-001",UUID.randomUUID(),"OVERDUE",java.time.LocalDate.of(2026,12,1),null);
        var invalidOffset=new WhatsAppMessageQueueService.EnqueueRequest("+919876543210","fee_reminder","en",Map.of(),
            "idem-key-001",UUID.randomUUID(),"OVERDUE",java.time.LocalDate.of(2026,12,1),2);
        assertThrows(IllegalArgumentException.class,()->service.enqueue(tenant,incomplete));
        assertThrows(IllegalArgumentException.class,()->service.enqueue(tenant,invalidOffset));
        verify(db,never()).queryForMap(anyString(),any(Object[].class));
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

    @Test
    void homeworkAssignmentLinkageIsPersistedAndIncludedInIdempotency() throws Exception {
        UUID id=UUID.randomUUID(),student=UUID.randomUUID(),assignment=UUID.randomUUID(),batch=UUID.randomUUID();
        java.time.LocalDateTime dueAt=java.time.LocalDateTime.of(2026,12,5,18,30);
        String json="{}";
        Map<String,Object> existing=existingProtected(id,"+919876543210","homework_assigned","en",digest(json),"PENDING_POLICY");
        existing.put("recipient_owner_type","STUDENT");existing.put("recipient_student_id",student);
        existing.put("assignment_id",assignment);existing.put("assignment_batch_id",batch);existing.put("assignment_due_at",dueAt);
        readyWithExisting(existing);when(db.update(anyString(),any(Object[].class))).thenReturn(1);
        var request=new WhatsAppMessageQueueService.EnqueueRequest("+919876543210","homework_assigned","en",Map.of(),
            "homework-idem-01",null,null,null,null,"STUDENT",student,null,assignment,batch,dueAt);
        service.enqueue(tenant,request);
        ArgumentCaptor<Object[]> args=ArgumentCaptor.forClass(Object[].class);
        verify(db).update(anyString(),args.capture());
        assertEquals(assignment,args.getValue()[15]);assertEquals(batch,args.getValue()[16]);assertEquals(dueAt,args.getValue()[17]);
    }

    @Test
    void homeworkIdempotencyKeyCannotBeReusedForDifferentAssignment() throws Exception {
        UUID student=UUID.randomUUID(),oldAssignment=UUID.randomUUID(),batch=UUID.randomUUID();
        String json="{}";
        Map<String,Object> existing=existingProtected(UUID.randomUUID(),"+919876543210","homework_assigned","en",digest(json),"PENDING_POLICY");
        existing.put("recipient_owner_type","STUDENT");existing.put("recipient_student_id",student);
        existing.put("assignment_id",oldAssignment);existing.put("assignment_batch_id",batch);existing.put("assignment_due_at",null);
        readyWithExisting(existing);when(db.update(anyString(),any(Object[].class))).thenReturn(0);
        var request=new WhatsAppMessageQueueService.EnqueueRequest("+919876543210","homework_assigned","en",Map.of(),
            "homework-idem-02",null,null,null,null,"STUDENT",student,null,UUID.randomUUID(),batch,null);
        assertThrows(IllegalArgumentException.class,()->service.enqueue(tenant,request));
    }

    @Test
    void homeworkLinkageRequiresAssignmentBatchAndVerifiedStudentRecipient() {
        var missingBatch=new WhatsAppMessageQueueService.EnqueueRequest("+919876543210","homework_assigned","en",Map.of(),
            "homework-idem-03",null,null,null,null,"STUDENT",UUID.randomUUID(),null,UUID.randomUUID(),null,null);
        var payloadPath=new WhatsAppMessageQueueService.EnqueueRequest("+919876543210","homework_assigned","en",Map.of(),
            "homework-idem-04",null,null,null,null,"PAYLOAD_PATH",null,null,UUID.randomUUID(),UUID.randomUUID(),null);
        assertThrows(IllegalArgumentException.class,()->service.enqueue(tenant,missingBatch));
        assertThrows(IllegalArgumentException.class,()->service.enqueue(tenant,payloadPath));
        verify(db,never()).queryForMap(anyString(),any(Object[].class));
    }
}
