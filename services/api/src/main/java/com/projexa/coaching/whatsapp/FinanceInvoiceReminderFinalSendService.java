package com.projexa.coaching.whatsapp;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Serializes a finance reminder's final provider request with invoice payment updates.
 *
 * The invoice row is locked only for the bounded final preflight/provider request. The
 * caller must keep finance reminder queueing disabled until the PostgreSQL concurrency
 * tests pass. Provider outcomes that cannot be confirmed are returned as ambiguous and
 * must never be retried automatically.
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
            @Value("${app.whatsapp.dispatch.finance-lock-timeout-ms:2000}") int lockTimeoutMillis) {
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
            super("Finance invoice dispatch lock could not be acquired within the configured timeout.");
        }
    }

    /**
     * Holds the invoice lock across the final fresh preflight and bounded provider request.
     * The Meta client has a 10-second request timeout; this transaction has a 12-second
     * ceiling and a separately bounded PostgreSQL lock wait.
     */
    @Transactional(timeout = 12)
    public Result send(WhatsAppMessageClaimService.ClaimedMessage claim) {
        if (claim == null || claim.tenantId() == null || claim.invoiceId() == null
                || claim.claimToken() == null || claim.id() == null) {
            return Result.denied("FINANCE_METADATA_INCOMPLETE");
        }

        db.execute("SET LOCAL lock_timeout = '" + lockTimeoutMillis + "ms'");

        if (!lockInvoice(claim)) return Result.denied("INVOICE_NOT_FOUND");
        if (!lockClaim(claim)) return Result.claimLost();
        if (claim.recipientHash() == null || !claim.recipientHash().matches("^[0-9a-f]{64}$")) {
            return Result.denied("LEGACY_RECIPIENT_NOT_PROTECTED");
        }
        lockRecipientConsent(claim);

        // This read-only method joins the current read-write transaction. Its invoice
        // snapshot is therefore read after the FOR UPDATE lock has been acquired.
        WhatsAppDispatchPreparationService.PreparationResult latest = preparation.prepare(claim);
        if (latest == null || !latest.ready()) {
            return Result.denied(latest == null ? "FINAL_PREPARATION_INVALID" : latest.reasonCode());
        }

        // Reserve capacity only after the invoice and claim locks are held. A lock timeout
        // therefore does not consume tenant rate capacity or a provider attempt.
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
            // A provider exception may happen after acceptance. Never turn it into a retry.
            sendResult = MetaWhatsAppCloudApi.SendResult.failure(
                    "Provider outcome is ambiguous.", false, true, null);
        }
        if (sendResult == null) {
            sendResult = MetaWhatsAppCloudApi.SendResult.failure(
                    "Provider outcome is ambiguous.", false, true, null);
        }
        return Result.provider(sendResult);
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

    private boolean lockInvoice(WhatsAppMessageClaimService.ClaimedMessage claim) {
        try {
            List<Map<String, Object>> rows = db.queryForList(
                    "select id from invoices where tenant_id=? and id=? for update",
                    claim.tenantId(), claim.invoiceId());
            return rows.size() == 1;
        } catch (DataAccessException failure) {
            if (isLockTimeout(failure)) throw new InvoiceLockTimeoutException();
            throw failure;
        }
    }

    private boolean lockClaim(WhatsAppMessageClaimService.ClaimedMessage claim) {
        try {
            List<Map<String, Object>> rows = db.queryForList("""
                select id from whatsapp_messages
                where id=? and tenant_id=? and status='PROCESSING' and claim_token=?
                  and invoice_id=? and reminder_kind=? and reminder_date=? and days_overdue=?
                for update
                """, claim.id(), claim.tenantId(), claim.claimToken(), claim.invoiceId(),
                claim.reminderKind(), claim.reminderDate(), claim.daysOverdue());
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
