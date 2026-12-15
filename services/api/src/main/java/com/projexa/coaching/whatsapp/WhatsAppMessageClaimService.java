package com.projexa.coaching.whatsapp;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Fenced queue claim and result primitive. Stale PROCESSING records are moved to
 * manual-review dead letter rather than resent after an ambiguous crash.
 */
@Service
public class WhatsAppMessageClaimService {
    private static final String CLAIM_SQL = """
        WITH candidate AS (
            SELECT id
            FROM whatsapp_messages
            WHERE status IN ('PENDING_POLICY','QUEUED','RETRY_WAIT')
              AND next_attempt_at <= now()
              AND attempt_count < 5
            ORDER BY next_attempt_at, created_at
            LIMIT 1
            FOR UPDATE SKIP LOCKED
        )
        UPDATE whatsapp_messages m
        SET status='PROCESSING', claim_token=?, claimed_at=now(),
            attempt_count=m.attempt_count+1, updated_at=now()
        FROM candidate
        WHERE m.id=candidate.id
        RETURNING m.id,m.tenant_id,m.recipient_e164,m.recipient_hash,m.recipient_ciphertext,
            m.template_name,m.template_language,m.parameters_ciphertext,m.parameters_digest,m.attempt_count,
            m.invoice_id,m.reminder_kind,m.reminder_date,m.days_overdue,
            m.recipient_owner_type,m.recipient_student_id,m.recipient_parent_id,
            m.assignment_id,m.assignment_batch_id,m.assignment_due_at
        """;
    private static final String FENCED_TRANSITION_SQL = """
        UPDATE whatsapp_messages
        SET status=?,next_attempt_at=COALESCE(?,next_attempt_at),
            provider_message_id=COALESCE(?,provider_message_id),last_error=?,
            claimed_at=NULL,claim_token=NULL,updated_at=now()
        WHERE id=? AND status='PROCESSING' AND claim_token=?
        """;
    private static final String RATE_LIMIT_DEFER_SQL = """
        UPDATE whatsapp_messages
        SET status='RETRY_WAIT',next_attempt_at=?,attempt_count=GREATEST(attempt_count-1,0),
            last_error='TENANT_RATE_LIMITED',claimed_at=NULL,claim_token=NULL,updated_at=now()
        WHERE id=? AND tenant_id=? AND status='PROCESSING' AND claim_token=?
        """;
    private static final String FINAL_SEND_LOCK_DEFER_SQL = """
        UPDATE whatsapp_messages
        SET status='RETRY_WAIT',next_attempt_at=?,attempt_count=GREATEST(attempt_count-1,0),
            last_error='FINAL_SEND_LOCK_TIMEOUT',claimed_at=NULL,claim_token=NULL,updated_at=now()
        WHERE id=? AND tenant_id=? AND status='PROCESSING' AND claim_token=?
        """;
    private static final String CURRENT_CLAIM_SQL = """
        SELECT EXISTS(SELECT 1 FROM whatsapp_messages
                     WHERE id=? AND tenant_id=? AND status='PROCESSING' AND claim_token=?)
        """;
    private static final String REAP_SQL = """
        UPDATE whatsapp_messages
        SET status='DEAD_LETTER',last_error='STALE_CLAIM_REQUIRES_REVIEW',
            claimed_at=NULL,claim_token=NULL,updated_at=now()
        WHERE status='PROCESSING' AND claimed_at IS NOT NULL AND claimed_at < ?
        """;
    private static final java.util.Set<String> RESULT_STATUSES =
        java.util.Set.of("SENT","FAILED","RETRY_WAIT","DEAD_LETTER","CANCELLED");

    private final JdbcTemplate db;

    public WhatsAppMessageClaimService(JdbcTemplate db) { this.db=db; }

    public record ClaimedMessage(UUID id, UUID tenantId, String recipientE164, String recipientHash,
                                String recipientCiphertext, String templateName, String templateLanguage,
                                String parametersCiphertext, String parametersDigest, int attemptCount,
                                UUID claimToken, UUID invoiceId, String reminderKind,
                                java.time.LocalDate reminderDate, Integer daysOverdue,
                                String recipientOwnerType, UUID recipientStudentId, UUID recipientParentId,
                                UUID assignmentId, UUID assignmentBatchId, LocalDateTime assignmentDueAt) {
        public ClaimedMessage(UUID id, UUID tenantId, String recipientE164, String recipientHash,
                String recipientCiphertext, String templateName, String templateLanguage,
                String parametersCiphertext, String parametersDigest, int attemptCount, UUID claimToken) {
            this(id,tenantId,recipientE164,recipientHash,recipientCiphertext,templateName,templateLanguage,
                parametersCiphertext,parametersDigest,attemptCount,claimToken,null,null,null,null,
                "LEGACY_UNVERIFIED",null,null,null,null,null);
        }
        public ClaimedMessage(UUID id, UUID tenantId, String recipientE164, String recipientHash,
                String recipientCiphertext, String templateName, String templateLanguage,
                String parametersCiphertext, String parametersDigest, int attemptCount, UUID claimToken,
                UUID invoiceId, String reminderKind, java.time.LocalDate reminderDate, Integer daysOverdue) {
            this(id,tenantId,recipientE164,recipientHash,recipientCiphertext,templateName,templateLanguage,
                parametersCiphertext,parametersDigest,attemptCount,claimToken,invoiceId,reminderKind,
                reminderDate,daysOverdue,"LEGACY_UNVERIFIED",null,null,null,null,null);
        }
        public ClaimedMessage(UUID id, UUID tenantId, String recipientE164, String recipientHash,
                String recipientCiphertext, String templateName, String templateLanguage,
                String parametersCiphertext, String parametersDigest, int attemptCount, UUID claimToken,
                UUID invoiceId, String reminderKind, java.time.LocalDate reminderDate, Integer daysOverdue,
                String recipientOwnerType, UUID recipientStudentId, UUID recipientParentId) {
            this(id,tenantId,recipientE164,recipientHash,recipientCiphertext,templateName,templateLanguage,
                parametersCiphertext,parametersDigest,attemptCount,claimToken,invoiceId,reminderKind,
                reminderDate,daysOverdue,recipientOwnerType,recipientStudentId,recipientParentId,null,null,null);
        }
    }

    @Transactional
    public Optional<ClaimedMessage> claimNext() {
        UUID token=UUID.randomUUID();
        List<Map<String,Object>> rows=db.queryForList(CLAIM_SQL,new Object[]{token});
        if(rows.isEmpty()) return Optional.empty();
        Map<String,Object> row=rows.get(0);
        return Optional.of(new ClaimedMessage(uuid(row,"id"),uuid(row,"tenant_id"),
            text(row,"recipient_e164"),text(row,"recipient_hash"),text(row,"recipient_ciphertext"),
            text(row,"template_name"),text(row,"template_language"),text(row,"parameters_ciphertext"),
            text(row,"parameters_digest"),number(row,"attempt_count"),token,nullableUuid(row,"invoice_id"),
            text(row,"reminder_kind"),nullableDate(row,"reminder_date"),nullableNumber(row,"days_overdue"),
            text(row,"recipient_owner_type"),nullableUuid(row,"recipient_student_id"),nullableUuid(row,"recipient_parent_id"),
            nullableUuid(row,"assignment_id"),nullableUuid(row,"assignment_batch_id"),nullableLocalDateTime(row,"assignment_due_at")));
    }

    /** Persist only while this worker still owns the processing claim. */
    @Transactional
    public boolean transition(UUID messageId, UUID claimToken, String status, Instant nextAttemptAt,
                             String providerMessageId, String lastError) {
        if(messageId==null||claimToken==null) throw new IllegalArgumentException("Message ID and claim token are required.");
        if(status==null||!RESULT_STATUSES.contains(status)) throw new IllegalArgumentException("Message result status is invalid.");
        if("RETRY_WAIT".equals(status)&&nextAttemptAt==null) throw new IllegalArgumentException("Retry time is required.");
        if(!"RETRY_WAIT".equals(status)&&nextAttemptAt!=null) throw new IllegalArgumentException("Retry time is only valid for RETRY_WAIT.");
        if("SENT".equals(status)&&(providerMessageId==null||providerMessageId.isBlank()||providerMessageId.length()>128))
            throw new IllegalArgumentException("A confirmed provider message ID is required for SENT.");
        if(!"SENT".equals(status)&&providerMessageId!=null) throw new IllegalArgumentException("Provider message ID is only valid for SENT.");
        if(lastError!=null&&(lastError.length()>255||lastError.contains("\n")||lastError.contains("\r")))
            throw new IllegalArgumentException("Message error text is invalid.");
        Timestamp retry=nextAttemptAt==null?null:Timestamp.from(nextAttemptAt);
        return db.update(FENCED_TRANSITION_SQL,status,retry,providerMessageId,lastError,messageId,claimToken)==1;
    }

    /** Throttled claims are deferred without consuming a provider-attempt budget. */
    @Transactional
    public boolean deferRateLimited(UUID messageId, UUID tenantId, UUID claimToken, Instant retryAt) {
        if(messageId==null||tenantId==null||claimToken==null||retryAt==null)
            throw new IllegalArgumentException("Message, tenant, claim token and retry time are required.");
        return db.update(RATE_LIMIT_DEFER_SQL,Timestamp.from(retryAt),messageId,tenantId,claimToken)==1;
    }

    /** Defers any final-send claim when a policy-state lock is contended; no provider attempt was made. */
    @Transactional
    public boolean deferFinalSendLockContention(UUID messageId, UUID tenantId, UUID claimToken, Instant retryAt) {
        if(messageId==null||tenantId==null||claimToken==null||retryAt==null)
            throw new IllegalArgumentException("Message, tenant, claim token and retry time are required.");
        return db.update(FINAL_SEND_LOCK_DEFER_SQL,Timestamp.from(retryAt),messageId,tenantId,claimToken)==1;
    }

    /** Backward-compatible alias for older finance-specific callers and tests. */
    @Transactional
    public boolean deferFinanceLockContention(UUID messageId, UUID tenantId, UUID claimToken, Instant retryAt) {
        return deferFinalSendLockContention(messageId,tenantId,claimToken,retryAt);
    }

    @Transactional(readOnly=true)
    public boolean isClaimCurrent(UUID messageId, UUID tenantId, UUID claimToken) {
        if(messageId==null||tenantId==null||claimToken==null)return false;
        Boolean current=db.queryForObject(CURRENT_CLAIM_SQL,Boolean.class,messageId,tenantId,claimToken);
        return Boolean.TRUE.equals(current);
    }

    /** Stale claims are never automatically resent; their provider outcome is ambiguous. */
    @Transactional
    public int deadLetterStaleClaims(Instant cutoff) {
        if(cutoff==null) throw new IllegalArgumentException("Stale-claim cutoff is required.");
        return db.update(REAP_SQL,Timestamp.from(cutoff));
    }

    private UUID nullableUuid(Map<String,Object> row,String key) {
        Object value=row.get(key);return value==null?null:value instanceof UUID id?id:UUID.fromString(value.toString());
    }
    private java.time.LocalDate nullableDate(Map<String,Object> row,String key) {
        Object value=row.get(key);if(value==null)return null;
        if(value instanceof java.time.LocalDate d)return d;
        if(value instanceof java.sql.Date d)return d.toLocalDate();
        return java.time.LocalDate.parse(value.toString());
    }
    private Integer nullableNumber(Map<String,Object> row,String key) {
        Object value=row.get(key);return value==null?null:value instanceof Number n?n.intValue():Integer.valueOf(value.toString());
    }
    private LocalDateTime nullableLocalDateTime(Map<String,Object> row,String key) {
        Object value=row.get(key);
        if(value==null)return null;
        if(value instanceof Timestamp timestamp)return timestamp.toLocalDateTime();
        if(value instanceof LocalDateTime dateTime)return dateTime;
        return LocalDateTime.parse(value.toString().replace(' ','T'));
    }
    private UUID uuid(Map<String,Object> row,String key) {
        Object value=row.get(key); if(value==null) throw new IllegalStateException("Claimed message is missing "+key+".");
        return value instanceof UUID id?id:UUID.fromString(value.toString());
    }
    private String text(Map<String,Object> row,String key){Object value=row.get(key);return value==null?null:value.toString();}
    private int number(Map<String,Object> row,String key){Object value=row.get(key);return value instanceof Number n?n.intValue():Integer.parseInt(String.valueOf(value));}
}
