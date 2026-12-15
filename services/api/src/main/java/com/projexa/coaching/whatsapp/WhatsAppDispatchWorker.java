package com.projexa.coaching.whatsapp;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Fenced asynchronous WhatsApp dispatch worker. Sending is disabled by default and
 * requires an explicit deployment-level gate. Ambiguous provider outcomes are never
 * retried automatically.
 */
@Service
public class WhatsAppDispatchWorker {
    private static final Logger log = LoggerFactory.getLogger(WhatsAppDispatchWorker.class);
    private static final Duration STALE_CLAIM_AGE = Duration.ofMinutes(10);
    private static final int MAX_ATTEMPTS = 5;
    private static final Duration INITIAL_BACKOFF = Duration.ofSeconds(30);
    private static final Duration MAX_BACKOFF = Duration.ofMinutes(15);

    private final WhatsAppMessageClaimService claims;
    private final WhatsAppDispatchPreparationService preparation;
    private final WhatsAppTenantRateLimitService rateLimit;
    private final MetaWhatsAppCloudApi provider;
    private final FinanceInvoiceReminderFinalSendService financeFinalSend;
    private final boolean enabled;

    @Autowired
    public WhatsAppDispatchWorker(WhatsAppMessageClaimService claims,
            WhatsAppDispatchPreparationService preparation,
            WhatsAppTenantRateLimitService rateLimit, MetaWhatsAppCloudApi provider,
            FinanceInvoiceReminderFinalSendService financeFinalSend,
            @Value("${app.whatsapp.dispatch.enabled:false}") boolean enabled) {
        this.claims = claims;
        this.preparation = preparation;
        this.rateLimit = rateLimit;
        this.provider = provider;
        this.financeFinalSend = financeFinalSend;
        this.enabled = enabled;
    }

    /** Compatibility constructor for focused non-finance worker tests. */
    WhatsAppDispatchWorker(WhatsAppMessageClaimService claims,
            WhatsAppDispatchPreparationService preparation,
            WhatsAppTenantRateLimitService rateLimit, MetaWhatsAppCloudApi provider,
            boolean enabled) {
        this(claims, preparation, rateLimit, provider, null, enabled);
    }

    @Scheduled(fixedDelayString = "${app.whatsapp.dispatch.poll-ms:5000}")
    public void scheduledTick() {
        runOnce();
    }

    /** Processes at most one queue record; false means disabled or no claim was acquired. */
    public boolean runOnce() {
        if (!enabled) return false;
        try {
            claims.deadLetterStaleClaims(Instant.now().minus(STALE_CLAIM_AGE));
        } catch (RuntimeException reaperFailure) {
            log.warn("WhatsApp stale-claim recovery failed; continuing with a bounded claim attempt");
        }

        Optional<WhatsAppMessageClaimService.ClaimedMessage> next;
        try {
            next = claims.claimNext();
        } catch (RuntimeException claimFailure) {
            log.warn("WhatsApp queue claim failed");
            return false;
        }
        if (next.isEmpty()) return false;
        return dispatch(next.get());
    }

    private boolean dispatch(WhatsAppMessageClaimService.ClaimedMessage claim) {
        WhatsAppDispatchPreparationService.PreparationResult initial;
        try {
            initial = preparation.prepare(claim);
        } catch (RuntimeException preflightFailure) {
            return retryOrDeadLetter(claim, "PREPARATION_INTERNAL_FAILURE");
        }
        if (!initial.ready()) return persistPolicyDenial(claim, initial.reasonCode());

        // Production uses one proxied final-send boundary for every message type.
        // The compatibility constructor keeps the legacy non-finance path for focused tests only.
        if (financeFinalSend != null) return dispatchFinalSend(claim);
        if (claim.invoiceId() != null) {
            return persist(claim, "DEAD_LETTER", null, null, "FINAL_SEND_BOUNDARY_UNAVAILABLE");
        }

        WhatsAppTenantRateLimitService.Reservation reservation;
        try {
            reservation = rateLimit.reserve(claim.tenantId(), claim.claimToken());
        } catch (RuntimeException reservationFailure) {
            return retryOrDeadLetter(claim, "RATE_RESERVATION_FAILURE");
        }
        if (reservation == null || reservation.outcome() == null) {
            return persist(claim, "DEAD_LETTER", null, null, "RATE_RESERVATION_INVALID");
        }
        if (reservation.outcome() == WhatsAppTenantRateLimitService.Outcome.THROTTLED) {
            if (reservation.retryAt() == null) {
                return retryOrDeadLetter(claim, "RATE_LIMIT_RETRY_TIME_MISSING");
            }
            boolean deferred = claims.deferRateLimited(claim.id(), claim.tenantId(),
                claim.claimToken(), reservation.retryAt());
            if (!deferred) log.warn("WhatsApp rate-limit deferral was not fenced for message {}", claim.id());
            return deferred;
        }
        if (reservation.outcome() == WhatsAppTenantRateLimitService.Outcome.DUPLICATE) {
            return persist(claim, "DEAD_LETTER", null, null, "DUPLICATE_RESERVATION_REQUIRES_REVIEW");
        }

        // Recheck settings, approved template, mapping and consent after reserving capacity.
        WhatsAppDispatchPreparationService.PreparationResult latest;
        try {
            latest = preparation.prepare(claim);
        } catch (RuntimeException preflightFailure) {
            return retryOrDeadLetter(claim, "FINAL_PREPARATION_FAILURE");
        }
        if (!latest.ready()) return persistPolicyDenial(claim, latest.reasonCode());

        // Fence immediately before the external side effect. A lost claim is not resent.
        try {
            if (!claims.isClaimCurrent(claim.id(), claim.tenantId(), claim.claimToken())) {
                log.warn("WhatsApp claim is no longer current; provider send skipped for message {}", claim.id());
                return false;
            }
        } catch (RuntimeException fenceFailure) {
            return retryOrDeadLetter(claim, "FINAL_CLAIM_CHECK_FAILURE");
        }

        MetaWhatsAppCloudApi.SendResult result;
        try {
            WhatsAppDispatchPreparationService.PreparedDispatch prepared = latest.prepared();
            result = provider.sendTemplate(prepared.phoneNumberId(), prepared.accessToken(),
                prepared.graphApiVersion(), prepared.recipient(), prepared.templateName(),
                prepared.language(), prepared.components());
        } catch (RuntimeException providerFailure) {
            // The provider may have accepted the request before an unexpected exception.
            return persist(claim, "DEAD_LETTER", null, null, "PROVIDER_OUTCOME_AMBIGUOUS");
        }
        return persistProviderResult(claim, result);
    }

    private boolean dispatchFinalSend(WhatsAppMessageClaimService.ClaimedMessage claim) {
        FinanceInvoiceReminderFinalSendService.Result result;
        try {
            result = financeFinalSend.sendAny(claim);
        } catch (FinanceInvoiceReminderFinalSendService.InvoiceLockTimeoutException lockTimeout) {
            boolean deferred = claims.deferFinalSendLockContention(claim.id(), claim.tenantId(),
                    claim.claimToken(), Instant.now().plusSeconds(15));
            if (!deferred) log.warn("WhatsApp final-send lock deferral was not fenced for message {}", claim.id());
            return deferred;
        } catch (RuntimeException boundaryFailure) {
            // The provider may have accepted before a transaction/connection failure surfaced.
            return persist(claim, "DEAD_LETTER", null, null,
                    "FINAL_SEND_BOUNDARY_FAILURE_REQUIRES_REVIEW");
        }
        if (result == null) {
            return persist(claim, "DEAD_LETTER", null, null, "FINAL_SEND_RESULT_INVALID");
        }
        return switch (result.outcome()) {
            case CLAIM_LOST -> false;
            case DENIED -> persistPolicyDenial(claim, result.reasonCode());
            case THROTTLED -> result.retryAt() == null
                    ? persist(claim, "DEAD_LETTER", null, null, "RATE_LIMIT_RETRY_TIME_MISSING")
                    : claims.deferRateLimited(claim.id(), claim.tenantId(), claim.claimToken(), result.retryAt());
            case DUPLICATE_RESERVATION -> persist(claim, "DEAD_LETTER", null, null,
                    "DUPLICATE_RESERVATION_REQUIRES_REVIEW");
            case PROVIDER_RESULT -> persistProviderResult(claim, result.providerResult());
        };
    }

    private boolean persistProviderResult(WhatsAppMessageClaimService.ClaimedMessage claim,
            MetaWhatsAppCloudApi.SendResult result) {
        if (result == null) return persist(claim, "DEAD_LETTER", null, null, "PROVIDER_OUTCOME_AMBIGUOUS");
        if (result.successful()) {
            String providerId = result.providerMessageId();
            if (providerId == null || providerId.isBlank() || providerId.length() > 128) {
                return persist(claim, "DEAD_LETTER", null, null, "PROVIDER_ID_UNCONFIRMED");
            }
            return persist(claim, "SENT", null, providerId, null);
        }
        if (result.ambiguous()) return persist(claim, "DEAD_LETTER", null, null, "PROVIDER_OUTCOME_AMBIGUOUS");
        if (result.retryable()) return retryOrDeadLetter(claim, "PROVIDER_RETRYABLE_FAILURE");
        return persist(claim, "FAILED", null, null, "PROVIDER_REJECTED");
    }

    private boolean persistPolicyDenial(WhatsAppMessageClaimService.ClaimedMessage claim, String reason) {
        String code = safeCode(reason == null ? "POLICY_DENIED" : reason);
        String status = switch (code) {
            case "SETTINGS_DISABLED", "SETTINGS_NOT_CONFIGURED", "TENANT_NOT_FOUND", "TENANT_INACTIVE",
                    "TEMPLATE_NOT_REGISTERED", "TEMPLATE_NOT_APPROVED", "CONSENT_REVOKED",
                    "CONSENT_NOT_FOUND", "CONSENT_INVALID", "RECIPIENT_SUPPRESSED",
                    "INVOICE_NOT_FOUND", "INVOICE_NOT_REMINDER_ELIGIBLE", "RECIPIENT_OWNER_METADATA_LEGACY",
                    "RECIPIENT_OWNER_METADATA_INVALID", "REMINDER_DATE_STALE",
                    "REMINDER_OFFSET_STALE", "RECIPIENT_NO_LONGER_LINKED", "STUDENT_INACTIVE",
                    "HOMEWORK_ASSIGNMENT_STALE", "HOMEWORK_ASSIGNMENT_METADATA_INVALID",
                    "HOMEWORK_ENROLLMENT_INACTIVE",
                    "TENANT_TIMEZONE_INVALID", "FINANCE_METADATA_INCOMPLETE" -> "CANCELLED";
            default -> "FAILED";
        };
        return persist(claim, status, null, null, code);
    }

    private boolean retryOrDeadLetter(WhatsAppMessageClaimService.ClaimedMessage claim, String code) {
        if (claim.attemptCount() >= MAX_ATTEMPTS) {
            return persist(claim, "DEAD_LETTER", null, null, safeCode(code + "_ATTEMPTS_EXHAUSTED"));
        }
        long exponent = Math.min(Math.max(claim.attemptCount() - 1, 0), 5);
        long delaySeconds = Math.min(MAX_BACKOFF.toSeconds(), INITIAL_BACKOFF.toSeconds() * (1L << exponent));
        return persist(claim, "RETRY_WAIT", Instant.now().plusSeconds(delaySeconds), null, safeCode(code));
    }

    private boolean persist(WhatsAppMessageClaimService.ClaimedMessage claim, String status,
            Instant retryAt, String providerMessageId, String errorCode) {
        boolean saved = claims.transition(claim.id(), claim.claimToken(), status, retryAt,
            providerMessageId, errorCode);
        if (!saved) log.warn("WhatsApp result was not persisted by the current claim for message {}", claim.id());
        return saved;
    }

    private String safeCode(String code) {
        String normalized = code.replaceAll("[^A-Za-z0-9_]", "_");
        return normalized.length() > 200 ? normalized.substring(0, 200) : normalized;
    }
}
