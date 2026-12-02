package com.projexa.coaching.whatsapp;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLException;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Shared final-send transaction boundary for WhatsApp messages.
 *
 * The bounded provider request is serialized with tenant lifecycle, tenant settings,
 * approved template metadata, recipient consent, optional invoice payment state and
 * the fenced queue claim. Provider outcomes that cannot be confirmed are never retried.
 */
@Service
public class FinanceInvoiceReminderFinalSendService {
    private final JdbcTemplate db;
    private final WhatsAppDispatchPreparationService preparation;
    private final WhatsAppTenantRateLimitService rateLimit;
    private final MetaWhatsAppCloudApi provider;
    private final int lockTimeoutMillis;

    @Autowired
    public FinanceInvoiceReminderFinalSendService(JdbcTemplate db,
            WhatsAppDispatchPreparationService preparation,
            WhatsAppTenantRateLimitService rateLimit,
            MetaWhatsAppCloudApi provider,
            @Value("${app.whatsapp.dispatch.final-send-lock-timeout-ms:${app.whatsapp.dispatch.finance-lock-timeout-ms:2000}}") int lockTimeoutMillis) {
        if (lockTimeoutMillis < 50 || lockTimeoutMillis > 5000) {
            throw new IllegalArgumentException("Finance dispatch lock timeout must be between 50 and 5000 milliseconds.");
        }
        this.db = db;
        this.preparation = preparation;
        this.rateLimit = rateLimit;
        this.provider = provider;
        this.lockTimeoutMillis = lockTimeoutMillis;
    }

    public enum Outcome {
        CLAIM_LOST, DENIED, THROTTLED, DUPLICATE_RESERVATION, PROVIDER_RESULT
    }

    public record Result(Outcome outcome, String reasonCode, Instant retryAt,
                        MetaWhatsAppCloudApi.SendResult providerResult) {
        static Result claimLost() { return new Result(Outcome.CLAIM_LOST, "CLAIM_LOST", null, null); }
        static Result denied(String code) { return new Result(Outcome.DENIED, code, null, null); }
        static Result throttled(Instant retryAt) { return new Result(Outcome.THROTTLED, "TENANT_RATE_LIMITED", retryAt, null); }
        static Result duplicate() { return new Result(Outcome.DUPLICATE_RESERVATION, "DUPLICATE_RESERVATION_REQUIRES_REVIEW", null, null); }
        static Result provider(MetaWhatsAppCloudApi.SendResult result) { return new Result(Outcome.PROVIDER_RESULT, null, null, result); }
    }

    public static class InvoiceLockTimeoutException extends RuntimeException {
        public InvoiceLockTimeoutException() {
            super("WhatsApp final-send state lock could not be acquired within the configured timeout.");
        }
    }

    /** Finance-only compatibility entry point; finance claims must carry invoice linkage. */
    @Transactional(timeout = 16)
    public Result send(WhatsAppMessageClaimService.ClaimedMessage claim) {
        if (claim == null || claim.invoiceId() == null) {
            return Result.denied("FINANCE_METADATA_INCOMPLETE");
        }
        return sendLocked(claim);
    }

    /** Shared entry point used by the production worker for every WhatsApp message type. */
    @Transactional(timeout = 16)
    public Result sendAny(WhatsAppMessageClaimService.ClaimedMessage claim) {
        return sendLocked(claim);
    }

    private Result sendLocked(WhatsAppMessageClaimService.ClaimedMessage claim) {
        if (claim == null || claim.tenantId() == null || claim.claimToken() == null || claim.id() == null
                || claim.recipientHash() == null || !claim.recipientHash().matches("^[0-9a-f]{64}$")
                || claim.templateName() == null || claim.templateLanguage() == null) {
            return Result.denied("FINAL_SEND_METADATA_INCOMPLETE");
        }

        db.execute("SET LOCAL lock_timeout = '" + lockTimeoutMillis + "ms'");

        // Shared row locks allow concurrent sends but block tenant suspension, settings
        // updates and template changes until this bounded provider request completes.
        String tenantStatus = lockTenant(claim);
        if (tenantStatus == null) return Result.denied("TENANT_NOT_FOUND");
        if (!"ACTIVE".equals(tenantStatus)) return Result.denied("TENANT_INACTIVE");

        Map<String,Object> settings = lockSettings(claim);
        if (settings == null) return Result.denied("SETTINGS_NOT_CONFIGURED");
        if (!Boolean.TRUE.equals(settings.get("enabled"))
                || !"CONNECTED".equals(String.valueOf(settings.get("connection_status")))) {
            return Result.denied("SETTINGS_DISABLED");
        }

        String templateStatus = lockTemplate(claim);
        if (templateStatus == null) return Result.denied("TEMPLATE_NOT_REGISTERED");
        if (!"APPROVED".equals(templateStatus)) return Result.denied("TEMPLATE_NOT_APPROVED");

        // Must use the same tenant + recipient-hash advisory lock as optIn/optOut.
        lockRecipientConsent(claim);

        // Invoice linkage is optional for general WhatsApp actions. When present, payment
        // verification and this provider side effect serialize on the invoice row.
        UUID invoiceStudentId = null;
        if (claim.invoiceId() != null) {
            invoiceStudentId = lockInvoiceStudent(claim);
            if (invoiceStudentId == null) return Result.denied("INVOICE_NOT_FOUND");
        }
        String homeworkDenial = lockHomeworkAssignment(claim);
        if (homeworkDenial != null) return Result.denied(homeworkDenial);
        if (!lockClaim(claim)) return Result.claimLost();

        // Every policy input is re-read after the locks are held.
        WhatsAppDispatchPreparationService.PreparationResult latest = preparation.prepare(claim);
        if (latest == null || !latest.ready()) {
            return Result.denied(latest == null ? "FINAL_PREPARATION_INVALID" : latest.reasonCode());
        }
        String ownerDenial;
        try {
            ownerDenial = lockRecipientOwner(claim,latest.prepared().recipient(),invoiceStudentId);
        } catch (DataAccessException failure) {
            if (isLockTimeout(failure)) throw new InvoiceLockTimeoutException();
            throw failure;
        }
        if (ownerDenial != null) return Result.denied(ownerDenial);
        String homeworkSubmissionDenial=lockHomeworkSubmission(claim);
        if(homeworkSubmissionDenial!=null)return Result.denied(homeworkSubmissionDenial);

        WhatsAppTenantRateLimitService.Reservation reservation;
        try {
            reservation = rateLimit.reserve(claim.tenantId(), claim.claimToken());
        } catch (DataAccessException failure) {
            if (isLockTimeout(failure)) throw new InvoiceLockTimeoutException();
            throw failure;
        }
        if (reservation == null || reservation.outcome() == null) {
            return Result.denied("RATE_RESERVATION_INVALID");
        }
        if (reservation.outcome() == WhatsAppTenantRateLimitService.Outcome.THROTTLED) {
            return reservation.retryAt() == null
                    ? Result.denied("RATE_LIMIT_RETRY_TIME_MISSING")
                    : Result.throttled(reservation.retryAt());
        }
        if (reservation.outcome() == WhatsAppTenantRateLimitService.Outcome.DUPLICATE) {
            return Result.duplicate();
        }

        WhatsAppDispatchPreparationService.PreparedDispatch prepared = latest.prepared();
        MetaWhatsAppCloudApi.SendResult sendResult;
        try {
            sendResult = provider.sendTemplate(prepared.phoneNumberId(), prepared.accessToken(),
                    prepared.graphApiVersion(), prepared.recipient(), prepared.templateName(),
                    prepared.language(), prepared.components());
        } catch (RuntimeException providerFailure) {
            // The provider may have accepted before an exception surfaced. Never retry blindly.
            sendResult = MetaWhatsAppCloudApi.SendResult.failure(
                    "Provider outcome is ambiguous.", false, true, null);
        }
        if (sendResult == null) {
            sendResult = MetaWhatsAppCloudApi.SendResult.failure(
                    "Provider outcome is ambiguous.", false, true, null);
        }
        return Result.provider(sendResult);
    }

    private String lockTenant(WhatsAppMessageClaimService.ClaimedMessage claim) {
        try {
            List<Map<String,Object>> rows = db.queryForList(
                    "select status from tenants where id=? for share", claim.tenantId());
            return rows.isEmpty() ? null : String.valueOf(rows.get(0).get("status"));
        } catch (DataAccessException failure) {
            if (isLockTimeout(failure)) throw new InvoiceLockTimeoutException();
            throw failure;
        }
    }

    private Map<String,Object> lockSettings(WhatsAppMessageClaimService.ClaimedMessage claim) {
        try {
            List<Map<String,Object>> rows = db.queryForList("""
                select enabled,connection_status from tenant_whatsapp_settings
                where tenant_id=? for share
                """, claim.tenantId());
            return rows.isEmpty() ? null : rows.get(0);
        } catch (DataAccessException failure) {
            if (isLockTimeout(failure)) throw new InvoiceLockTimeoutException();
            throw failure;
        }
    }

    private String lockTemplate(WhatsAppMessageClaimService.ClaimedMessage claim) {
        try {
            List<Map<String,Object>> rows = db.queryForList("""
                select provider_status from whatsapp_templates
                where tenant_id=? and template_name=? and template_language=? for share
                """, claim.tenantId(), claim.templateName(), claim.templateLanguage());
            return rows.isEmpty() ? null : String.valueOf(rows.get(0).get("provider_status"));
        } catch (DataAccessException failure) {
            if (isLockTimeout(failure)) throw new InvoiceLockTimeoutException();
            throw failure;
        }
    }

    private void lockRecipientConsent(WhatsAppMessageClaimService.ClaimedMessage claim) {
        try {
            db.queryForList("select pg_advisory_xact_lock(hashtext(?::text),hashtext(?::text))",
                    claim.tenantId().toString(), claim.recipientHash());
        } catch (DataAccessException failure) {
            if (isLockTimeout(failure)) throw new InvoiceLockTimeoutException();
            throw failure;
        }
    }

    private UUID lockInvoiceStudent(WhatsAppMessageClaimService.ClaimedMessage claim) {
        try {
            List<Map<String,Object>> rows=db.queryForList(
                    "select student_id from invoices where tenant_id=? and id=? for update",
                    claim.tenantId(),claim.invoiceId());
            return rows.isEmpty()?null:uuid(rows.get(0).get("student_id"));
        } catch (DataAccessException failure) {
            if (isLockTimeout(failure)) throw new InvoiceLockTimeoutException();
            throw failure;
        }
    }

    /**
     * Locks the exact assignment snapshot before the queue row. Homework update/delete
     * paths lock the assignment first; V54 FK actions then update message linkage.
     */
    private String lockHomeworkAssignment(WhatsAppMessageClaimService.ClaimedMessage claim) {
        UUID assignmentId=claim.assignmentId(),batchId=claim.assignmentBatchId();
        java.time.LocalDateTime dueAt=claim.assignmentDueAt();
        if(assignmentId==null&&batchId==null)return dueAt==null?null:"HOMEWORK_ASSIGNMENT_STALE";
        if(assignmentId==null||batchId==null||claim.invoiceId()!=null||claim.recipientStudentId()==null
                ||(!"STUDENT".equals(claim.recipientOwnerType())&&!"PRIMARY_GUARDIAN".equals(claim.recipientOwnerType())))
            return "HOMEWORK_ASSIGNMENT_METADATA_INVALID";
        try {
            List<Map<String,Object>> assignments=db.queryForList("""
                select a.id,t.timezone
                from assignments a
                join tenants t on t.id=a.tenant_id
                where a.tenant_id=? and a.id=? and a.batch_id=? and a.due_at is not distinct from ?
                for share of a
                """,claim.tenantId(),assignmentId,batchId,dueAt);
            if(assignments.size()!=1)return "HOMEWORK_ASSIGNMENT_STALE";
            if(dueAt!=null) {
                try {
                    ZoneId zone=ZoneId.of(String.valueOf(assignments.get(0).get("timezone")));
                    LocalDateTime tenantNow=LocalDateTime.ofInstant(Instant.now(),zone);
                    if(!dueAt.isAfter(tenantNow))return "HOMEWORK_ASSIGNMENT_PAST_DUE";
                } catch(DateTimeException invalidTimezone) {
                    return "HOMEWORK_TENANT_TIMEZONE_INVALID";
                }
            }
            List<Map<String,Object>> batches=db.queryForList("""
                select id from batches where tenant_id=? and id=? and status='ACTIVE' for share
                """,claim.tenantId(),batchId);
            return batches.size()==1?null:"HOMEWORK_ASSIGNMENT_STALE";
        } catch(DataAccessException failure) {
            if(isLockTimeout(failure))throw new InvoiceLockTimeoutException();
            throw failure;
        }
    }

    /**
     * Submission writers lock the assignment first, then student/enrollment, then the
     * submission row. This check follows that order and holds an existing submission row
     * through the bounded provider request.
     */
    private String lockHomeworkSubmission(WhatsAppMessageClaimService.ClaimedMessage claim) {
        if(claim.assignmentId()==null)return null;
        if(claim.recipientStudentId()==null)return "HOMEWORK_ASSIGNMENT_METADATA_INVALID";
        try {
            List<Map<String,Object>> rows=db.queryForList("""
                select status from assignment_submissions
                where tenant_id=? and assignment_id=? and student_id=?
                for share
                """,claim.tenantId(),claim.assignmentId(),claim.recipientStudentId());
            if(rows.isEmpty())return null;
            String status=String.valueOf(rows.get(0).get("status"));
            if("PENDING".equals(status))return null;
            if("SUBMITTED".equals(status)||"GRADED".equals(status)||"LATE".equals(status))
                return "HOMEWORK_ALREADY_SUBMITTED";
            return "HOMEWORK_SUBMISSION_STATUS_INVALID";
        } catch(DataAccessException failure) {
            if(isLockTimeout(failure))throw new InvoiceLockTimeoutException();
            throw failure;
        }
    }

    /**
     * Revalidates the current owner under row locks held through the provider request.
     * Explicit payload-path contacts remain available for non-finance messages; invoice
     * reminders must still resolve to the invoice student or current primary guardian.
     */
    private String lockRecipientOwner(WhatsAppMessageClaimService.ClaimedMessage claim,
                                      String recipient,UUID invoiceStudentId) {
        String type=claim.recipientOwnerType();
        UUID studentId=claim.recipientStudentId(),parentId=claim.recipientParentId(),tenantId=claim.tenantId();
        if (type==null||"LEGACY_UNVERIFIED".equals(type)) return "RECIPIENT_OWNER_METADATA_LEGACY";
        if (claim.assignmentId()!=null&&!"STUDENT".equals(type)&&!"PRIMARY_GUARDIAN".equals(type))
            return "HOMEWORK_ASSIGNMENT_METADATA_INVALID";
        if ("PAYLOAD_PATH".equals(type)) {
            if (studentId!=null||parentId!=null) return "RECIPIENT_OWNER_METADATA_INVALID";
            return invoiceStudentId==null?null:lockInvoiceRecipient(tenantId,invoiceStudentId,recipient);
        }
        if ("STUDENT".equals(type)) {
            if (studentId==null||parentId!=null) return "RECIPIENT_OWNER_METADATA_INVALID";
            if (invoiceStudentId!=null&&!invoiceStudentId.equals(studentId)) return "RECIPIENT_NO_LONGER_LINKED";
            return lockStudentRecipient(tenantId,studentId,recipient,claim.assignmentBatchId());
        }
        if ("PRIMARY_GUARDIAN".equals(type)) {
            if (studentId==null||parentId==null) return "RECIPIENT_OWNER_METADATA_INVALID";
            if (invoiceStudentId!=null&&!invoiceStudentId.equals(studentId)) return "RECIPIENT_NO_LONGER_LINKED";
            return lockGuardianRecipient(tenantId,studentId,parentId,recipient,claim.assignmentBatchId());
        }
        return "RECIPIENT_OWNER_METADATA_INVALID";
    }

    private String lockInvoiceRecipient(UUID tenantId,UUID studentId,String recipient) {
        Map<String,Object> student=lockStudentRow(tenantId,studentId);
        if (student==null) return "RECIPIENT_NO_LONGER_LINKED";
        if (!"ACTIVE".equals(text(student,"status"))) return "STUDENT_INACTIVE";
        if (recipient.equals(text(student,"phone"))) return null;
        return lockPrimaryGuardianRecipient(tenantId,studentId,null,recipient);
    }

    private String lockStudentRecipient(UUID tenantId,UUID studentId,String recipient,UUID assignmentBatchId) {
        Map<String,Object> student=lockStudentRow(tenantId,studentId);
        if (student==null) return "RECIPIENT_NO_LONGER_LINKED";
        if (!"ACTIVE".equals(text(student,"status"))) return "STUDENT_INACTIVE";
        String enrollmentDenial=lockActiveHomeworkEnrollment(tenantId,studentId,assignmentBatchId);
        if(enrollmentDenial!=null)return enrollmentDenial;
        return recipient.equals(text(student,"phone"))?null:"RECIPIENT_NO_LONGER_LINKED";
    }

    private String lockGuardianRecipient(UUID tenantId,UUID studentId,UUID parentId,String recipient,UUID assignmentBatchId) {
        Map<String,Object> student=lockStudentRow(tenantId,studentId);
        if (student==null) return "RECIPIENT_NO_LONGER_LINKED";
        if (!"ACTIVE".equals(text(student,"status"))) return "STUDENT_INACTIVE";
        String enrollmentDenial=lockActiveHomeworkEnrollment(tenantId,studentId,assignmentBatchId);
        if(enrollmentDenial!=null)return enrollmentDenial;
        return lockPrimaryGuardianRecipient(tenantId,studentId,parentId,recipient);
    }

    private String lockActiveHomeworkEnrollment(UUID tenantId,UUID studentId,UUID batchId) {
        if(batchId==null)return null;
        try {
            List<Map<String,Object>> rows=db.queryForList("""
                select id from enrollments
                where tenant_id=? and student_id=? and batch_id=? and status='ACTIVE'
                for share
                """,tenantId,studentId,batchId);
            return rows.isEmpty()?"HOMEWORK_ENROLLMENT_INACTIVE":null;
        } catch(DataAccessException failure) {
            if(isLockTimeout(failure))throw new InvoiceLockTimeoutException();
            throw failure;
        }
    }

    private Map<String,Object> lockStudentRow(UUID tenantId,UUID studentId) {
        List<Map<String,Object>> rows=db.queryForList(
                "select status,phone from students where tenant_id=? and id=? for share",tenantId,studentId);
        return rows.isEmpty()?null:rows.get(0);
    }

    private String lockPrimaryGuardianRecipient(UUID tenantId,UUID studentId,UUID expectedParentId,String recipient) {
        List<Map<String,Object>> links=db.queryForList("""
            select parent_id from student_parents
            where tenant_id=? and student_id=? and is_primary=true
            for share
            """,tenantId,studentId);
        if (links.size()!=1) return "RECIPIENT_NO_LONGER_LINKED";
        UUID currentParent=uuid(links.get(0).get("parent_id"));
        if (currentParent==null||(expectedParentId!=null&&!expectedParentId.equals(currentParent))) {
            return "RECIPIENT_NO_LONGER_LINKED";
        }
        List<Map<String,Object>> parents=db.queryForList(
                "select phone from parents where tenant_id=? and id=? for share",tenantId,currentParent);
        if (parents.size()!=1) return "RECIPIENT_NO_LONGER_LINKED";
        return recipient.equals(text(parents.get(0),"phone"))?null:"RECIPIENT_NO_LONGER_LINKED";
    }

    private UUID uuid(Object value) {
        if (value==null) return null;
        return value instanceof UUID id?id:UUID.fromString(value.toString());
    }
    private String text(Map<String,Object> row,String key) {
        Object value=row.get(key);return value==null?null:value.toString();
    }

    private boolean lockClaim(WhatsAppMessageClaimService.ClaimedMessage claim) {
        try {
            List<Map<String, Object>> rows = db.queryForList("""
                select id from whatsapp_messages
                where id=? and tenant_id=? and status='PROCESSING' and claim_token=?
                  and invoice_id is not distinct from ?
                  and reminder_kind is not distinct from ?
                  and reminder_date is not distinct from ?
                  and days_overdue is not distinct from ?
                  and recipient_owner_type=?
                  and recipient_student_id is not distinct from ?
                  and recipient_parent_id is not distinct from ?
                  and assignment_id is not distinct from ?
                  and assignment_batch_id is not distinct from ?
                  and assignment_due_at is not distinct from ?
                for update
                """, claim.id(), claim.tenantId(), claim.claimToken(), claim.invoiceId(),
                claim.reminderKind(), claim.reminderDate(), claim.daysOverdue(),claim.recipientOwnerType(),
                claim.recipientStudentId(),claim.recipientParentId(),claim.assignmentId(),
                claim.assignmentBatchId(),claim.assignmentDueAt());
            return rows.size() == 1;
        } catch (DataAccessException failure) {
            if (isLockTimeout(failure)) throw new InvoiceLockTimeoutException();
            throw failure;
        }
    }

    private boolean isLockTimeout(Throwable failure) {
        for (Throwable current = failure; current != null; current = current.getCause()) {
            if (current instanceof SQLException sql && "55P03".equals(sql.getSQLState())) return true;
        }
        return false;
    }
}
