package com.projexa.coaching.whatsapp;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

@Service
public class WhatsAppMessageQueueService {
    private static final String SETTINGS_SQL =
        "select enabled,connection_status from tenant_whatsapp_settings where tenant_id=?";
    private static final String INSERT_SQL = """
        insert into whatsapp_messages(tenant_id,recipient_e164,recipient_hash,recipient_ciphertext,
            template_name,template_language,parameters_ciphertext,parameters_digest,idempotency_key,
            invoice_id,reminder_kind,reminder_date,days_overdue,
            recipient_owner_type,recipient_student_id,recipient_parent_id,
            assignment_id,assignment_batch_id,assignment_due_at,status)
        values(?,null,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,'PENDING_POLICY')
        on conflict (tenant_id,idempotency_key) do nothing
        """;
    private static final String LOOKUP_SQL = """
        select id,recipient_e164,recipient_hash,recipient_ciphertext,template_name,template_language,parameters_digest,status,
            invoice_id,reminder_kind,reminder_date,days_overdue,
            recipient_owner_type,recipient_student_id,recipient_parent_id,
            assignment_id,assignment_batch_id,assignment_due_at
        from whatsapp_messages where tenant_id=? and idempotency_key=?
        """;
    private static final int MAX_PARAMETERS = 20;
    private static final int MAX_PAYLOAD_BYTES = 8192;

    private final JdbcTemplate db;
    private final ObjectMapper mapper;
    private final WhatsAppCredentialCipher cipher;

    public WhatsAppMessageQueueService(JdbcTemplate db, ObjectMapper mapper, WhatsAppCredentialCipher cipher) {
        this.db = db;
        this.mapper = mapper;
        this.cipher = cipher;
    }

    public record EnqueueRequest(String recipientE164, String templateName, String templateLanguage,
                                Map<String,String> parameters, String idempotencyKey,
                                UUID invoiceId, String reminderKind, java.time.LocalDate reminderDate,
                                Integer daysOverdue, String recipientOwnerType,
                                UUID recipientStudentId, UUID recipientParentId,
                                UUID assignmentId, UUID assignmentBatchId, java.time.LocalDateTime assignmentDueAt) {
        public EnqueueRequest(String recipientE164, String templateName, String templateLanguage,
                Map<String,String> parameters, String idempotencyKey) {
            this(recipientE164,templateName,templateLanguage,parameters,idempotencyKey,
                null,null,null,null,"PAYLOAD_PATH",null,null,null,null,null);
        }
        public EnqueueRequest(String recipientE164, String templateName, String templateLanguage,
                Map<String,String> parameters, String idempotencyKey, UUID invoiceId,
                String reminderKind, java.time.LocalDate reminderDate, Integer daysOverdue) {
            this(recipientE164,templateName,templateLanguage,parameters,idempotencyKey,
                invoiceId,reminderKind,reminderDate,daysOverdue,"PAYLOAD_PATH",null,null,null,null,null);
        }
        public EnqueueRequest(String recipientE164, String templateName, String templateLanguage,
                Map<String,String> parameters, String idempotencyKey, UUID invoiceId,
                String reminderKind, java.time.LocalDate reminderDate, Integer daysOverdue,
                String recipientOwnerType, UUID recipientStudentId, UUID recipientParentId) {
            this(recipientE164,templateName,templateLanguage,parameters,idempotencyKey,
                invoiceId,reminderKind,reminderDate,daysOverdue,recipientOwnerType,recipientStudentId,
                recipientParentId,null,null,null);
        }
    }
    public record QueueResult(UUID messageId, String status, boolean idempotent) {}

    @Transactional
    public QueueResult enqueue(UUID tenantId, EnqueueRequest request) {
        Map<String,String> parameters = validateAndNormalize(request);
        String parameterJson = serialize(parameters);
        if (parameterJson.getBytes(StandardCharsets.UTF_8).length > MAX_PAYLOAD_BYTES) {
            throw new IllegalArgumentException("WhatsApp template parameters exceed the storage limit.");
        }
        validateReminderMetadata(request);
        validateRecipientOwner(request);
        validateAssignmentMetadata(request);
        String payloadDigest = digest(parameterJson);
        String payloadCiphertext = cipher.encrypt(tenantId, parameterJson);
        String recipientHash = cipher.fingerprint(tenantId, request.recipientE164());
        String recipientCiphertext = cipher.encrypt(tenantId, request.recipientE164());

        Map<String,Object> settings;
        try {
            settings = db.queryForMap(SETTINGS_SQL, tenantId);
        } catch (EmptyResultDataAccessException missingSettings) {
            throw new IllegalArgumentException("WhatsApp is not configured for this tenant.");
        }
        if (!Boolean.TRUE.equals(settings.get("enabled")) || !"CONNECTED".equals(settings.get("connection_status"))) {
            throw new IllegalArgumentException("WhatsApp must be enabled and connected before enqueueing.");
        }

        int inserted = db.update(INSERT_SQL, tenantId, recipientHash, recipientCiphertext, request.templateName(),
            request.templateLanguage(), payloadCiphertext, payloadDigest, request.idempotencyKey(),
            request.invoiceId(),request.reminderKind(),request.reminderDate(),request.daysOverdue(),
            request.recipientOwnerType(),request.recipientStudentId(),request.recipientParentId(),
            request.assignmentId(),request.assignmentBatchId(),request.assignmentDueAt());
        Map<String,Object> existing = db.queryForMap(LOOKUP_SQL, tenantId, request.idempotencyKey());
        if (inserted == 0 && !matches(existing, request, payloadDigest, recipientHash)) {
            throw new IllegalArgumentException("The idempotency key is already used for a different message.");
        }
        Object id = existing.get("id");
        if (id == null) throw new IllegalStateException("WhatsApp queue record was not persisted.");
        return new QueueResult(id instanceof UUID uuid ? uuid : UUID.fromString(id.toString()),
            String.valueOf(existing.get("status")), inserted == 0);
    }

    private void validateReminderMetadata(EnqueueRequest request) {
        boolean present=request.invoiceId()!=null||request.reminderKind()!=null
            ||request.reminderDate()!=null||request.daysOverdue()!=null;
        if(!present)return;
        if(request.invoiceId()==null||request.reminderKind()==null||request.reminderDate()==null
                ||request.daysOverdue()==null) {
            throw new IllegalArgumentException("Invoice reminder metadata must be complete.");
        }
        boolean due="DUE".equals(request.reminderKind())&&request.daysOverdue()==0;
        boolean overdue="OVERDUE".equals(request.reminderKind())&&java.util.Set.of(1,3,7).contains(request.daysOverdue());
        if(!due&&!overdue) throw new IllegalArgumentException("Invoice reminder offset is invalid.");
    }

    private Map<String,String> validateAndNormalize(EnqueueRequest request) {
        if (request == null) throw new IllegalArgumentException("WhatsApp message request is required.");
        if (request.recipientE164() == null || !request.recipientE164().matches("^\\+[1-9][0-9]{7,14}$")) {
            throw new IllegalArgumentException("Recipient must be a valid E.164 number.");
        }
        if (request.templateName() == null || !request.templateName().matches("^[a-z0-9_]{1,128}$")) {
            throw new IllegalArgumentException("Template name is invalid.");
        }
        if (request.templateLanguage() == null || !request.templateLanguage().matches("^[a-z]{2,3}([_-][A-Za-z]{2,8})?$")) {
            throw new IllegalArgumentException("Template language is invalid.");
        }
        if (request.idempotencyKey() == null || !request.idempotencyKey().matches("^[A-Za-z0-9._:-]{8,128}$")) {
            throw new IllegalArgumentException("Idempotency key must contain 8 to 128 safe characters.");
        }
        Map<String,String> input = request.parameters() == null ? Map.of() : request.parameters();
        if (input.size() > MAX_PARAMETERS) throw new IllegalArgumentException("Too many WhatsApp template parameters.");
        TreeMap<String,String> normalized = new TreeMap<>();
        for (Map.Entry<String,String> entry : input.entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            if (key == null || !key.matches("^[A-Za-z0-9_]{1,64}$") || value == null || value.length() > 1024) {
                throw new IllegalArgumentException("WhatsApp template parameter is invalid.");
            }
            normalized.put(key, value);
        }
        return normalized;
    }

    private boolean matches(Map<String,Object> row, EnqueueRequest request, String payloadDigest, String recipientHash) {
        Object storedHash = row.get("recipient_hash");
        boolean recipientMatches = storedHash != null
            ? Objects.equals(String.valueOf(storedHash), recipientHash)
            : Objects.equals(String.valueOf(row.get("recipient_e164")), request.recipientE164());
        return recipientMatches
            && Objects.equals(String.valueOf(row.get("template_name")), request.templateName())
            && Objects.equals(String.valueOf(row.get("template_language")), request.templateLanguage())
            && Objects.equals(String.valueOf(row.get("parameters_digest")), payloadDigest)
            && Objects.equals(nullableUuid(row.get("invoice_id")),request.invoiceId())
            && Objects.equals(row.get("reminder_kind"),request.reminderKind())
            && Objects.equals(nullableDate(row.get("reminder_date")),request.reminderDate())
            && Objects.equals(nullableInteger(row.get("days_overdue")),request.daysOverdue())
            && Objects.equals(String.valueOf(row.get("recipient_owner_type")),request.recipientOwnerType())
            && Objects.equals(nullableUuid(row.get("recipient_student_id")),request.recipientStudentId())
            && Objects.equals(nullableUuid(row.get("recipient_parent_id")),request.recipientParentId())
            && Objects.equals(nullableUuid(row.get("assignment_id")),request.assignmentId())
            && Objects.equals(nullableUuid(row.get("assignment_batch_id")),request.assignmentBatchId())
            && Objects.equals(nullableLocalDateTime(row.get("assignment_due_at")),request.assignmentDueAt());
    }

    private void validateAssignmentMetadata(EnqueueRequest request) {
        UUID assignmentId=request.assignmentId(),batchId=request.assignmentBatchId();
        java.time.LocalDateTime dueAt=request.assignmentDueAt();
        boolean present=assignmentId!=null||batchId!=null||dueAt!=null;
        if(!present)return;
        if(assignmentId==null||batchId==null) throw new IllegalArgumentException("Homework assignment linkage must include assignment and batch IDs.");
        if(request.invoiceId()!=null) throw new IllegalArgumentException("A WhatsApp message cannot carry both invoice and homework assignment linkage.");
        if(!"STUDENT".equals(request.recipientOwnerType())&&!"PRIMARY_GUARDIAN".equals(request.recipientOwnerType()))
            throw new IllegalArgumentException("Homework messages require a verified student or primary-guardian recipient.");
        if(request.recipientStudentId()==null) throw new IllegalArgumentException("Homework messages require the linked student identity.");
    }

    private void validateRecipientOwner(EnqueueRequest request) {
        String type=request.recipientOwnerType();
        UUID student=request.recipientStudentId(), parent=request.recipientParentId();
        if ("PAYLOAD_PATH".equals(type)) {
            if (student!=null||parent!=null) throw new IllegalArgumentException("Payload-path recipient cannot carry student or guardian ownership.");
            return;
        }
        if ("STUDENT".equals(type)) {
            if (student==null||parent!=null) throw new IllegalArgumentException("Student recipient ownership is incomplete.");
            return;
        }
        if ("PRIMARY_GUARDIAN".equals(type)) {
            if (student==null||parent==null) throw new IllegalArgumentException("Primary-guardian recipient ownership is incomplete.");
            return;
        }
        throw new IllegalArgumentException("WhatsApp recipient ownership type is invalid.");
    }

    private UUID nullableUuid(Object value) {
        if(value==null)return null;
        return value instanceof UUID id?id:UUID.fromString(value.toString());
    }
    private java.time.LocalDate nullableDate(Object value) {
        if(value==null)return null;
        if(value instanceof java.time.LocalDate date)return date;
        if(value instanceof java.sql.Date date)return date.toLocalDate();
        return java.time.LocalDate.parse(value.toString());
    }
    private Integer nullableInteger(Object value) {
        if(value==null)return null;
        return value instanceof Number n?n.intValue():Integer.valueOf(value.toString());
    }
    private java.time.LocalDateTime nullableLocalDateTime(Object value) {
        if(value==null)return null;
        if(value instanceof java.sql.Timestamp timestamp)return timestamp.toLocalDateTime();
        if(value instanceof java.time.LocalDateTime dateTime)return dateTime;
        return java.time.LocalDateTime.parse(value.toString().replace(' ','T'));
    }

    private String digest(String payload) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("WhatsApp template parameters could not be fingerprinted.");
        }
    }

    private String serialize(Map<String,String> parameters) {
        try {
            return mapper.writeValueAsString(parameters);
        } catch (Exception ex) {
            throw new IllegalStateException("WhatsApp template parameters could not be serialized.");
        }
    }
}
