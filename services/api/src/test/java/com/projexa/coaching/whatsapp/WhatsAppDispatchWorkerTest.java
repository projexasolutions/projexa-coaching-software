package com.projexa.coaching.whatsapp;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WhatsAppDispatchWorkerTest {
    private final WhatsAppMessageClaimService claims=mock(WhatsAppMessageClaimService.class);
    private final WhatsAppDispatchPreparationService preparation=mock(WhatsAppDispatchPreparationService.class);
    private final WhatsAppTenantRateLimitService rate=mock(WhatsAppTenantRateLimitService.class);
    private final MetaWhatsAppCloudApi provider=mock(MetaWhatsAppCloudApi.class);
    private final UUID tenant=UUID.randomUUID();
    private final UUID messageId=UUID.randomUUID();
    private final UUID token=UUID.randomUUID();
    private final WhatsAppMessageClaimService.ClaimedMessage claim=
        new WhatsAppMessageClaimService.ClaimedMessage(messageId,tenant,null,"hash","cipher",
            "fee_reminder","en","params","digest",1,token);
    private final WhatsAppDispatchPreparationService.PreparedDispatch prepared=
        new WhatsAppDispatchPreparationService.PreparedDispatch(messageId,tenant,"12345678901",
            "v27.0","token"," +919876543210".trim(),"fee_reminder","en",new ObjectMapper().createArrayNode());
    private final WhatsAppDispatchPreparationService.PreparationResult ready=
        new WhatsAppDispatchPreparationService.PreparationResult(prepared,"READY");
    private final WhatsAppDispatchWorker worker=new WhatsAppDispatchWorker(claims,preparation,rate,provider,true);

    private void claimed() { when(claims.claimNext()).thenReturn(Optional.of(claim)); }
    private void readyTwice() { when(preparation.prepare(claim)).thenReturn(ready,ready); }
    private void reserved() {
        when(rate.reserve(tenant,token)).thenReturn(new WhatsAppTenantRateLimitService.Reservation(
            WhatsAppTenantRateLimitService.Outcome.RESERVED,Instant.now(),null,1));
    }

    @Test void disabledGateDoesNotReapOrClaim() {
        var disabled=new WhatsAppDispatchWorker(claims,preparation,rate,provider,false);
        assertFalse(disabled.runOnce());
        verifyNoInteractions(claims,preparation,rate,provider);
    }

    @Test void noQueueMessageReturnsWithoutDispatch() {
        when(claims.claimNext()).thenReturn(Optional.empty());
        assertFalse(worker.runOnce());
        verify(claims).deadLetterStaleClaims(any(Instant.class));
        verifyNoInteractions(preparation,rate,provider);
    }

    @Test void initialConsentDenialCancelsWithoutRateReservationOrSend() {
        claimed();
        when(preparation.prepare(claim)).thenReturn(WhatsAppDispatchPreparationService.PreparationResult.denied("CONSENT_REVOKED"));
        when(claims.transition(messageId,token,"CANCELLED",null,null,"CONSENT_REVOKED")).thenReturn(true);
        assertTrue(worker.runOnce());
        verify(rate,never()).reserve(any(),any());
        verify(provider,never()).sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any());
    }

    @Test void throttledMessageDefersWithoutConsumingAttemptBudget() {
        claimed();
        when(preparation.prepare(claim)).thenReturn(ready);
        Instant retryAt=Instant.now().plusSeconds(60);
        when(rate.reserve(tenant,token)).thenReturn(new WhatsAppTenantRateLimitService.Reservation(
            WhatsAppTenantRateLimitService.Outcome.THROTTLED,Instant.now(),retryAt,30));
        when(claims.deferRateLimited(messageId,tenant,token,retryAt)).thenReturn(true);
        assertTrue(worker.runOnce());
        verify(claims).deferRateLimited(messageId,tenant,token,retryAt);
        verify(preparation,times(1)).prepare(claim);
        verify(provider,never()).sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any());
    }

    @Test void revalidatedConsentDenialAfterReservationSuppressesSend() {
        claimed();
        when(preparation.prepare(claim)).thenReturn(ready,
            WhatsAppDispatchPreparationService.PreparationResult.denied("CONSENT_REVOKED"));
        reserved();
        when(claims.transition(messageId,token,"CANCELLED",null,null,"CONSENT_REVOKED")).thenReturn(true);
        assertTrue(worker.runOnce());
        verify(claims,never()).isClaimCurrent(any(),any(),any());
        verify(provider,never()).sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any());
    }

    @Test void successfulSendPersistsProviderMessageIdWithClaimFence() {
        claimed();readyTwice();reserved();
        when(claims.isClaimCurrent(messageId,tenant,token)).thenReturn(true);
        when(provider.sendTemplate("12345678901","token","v27.0","+919876543210",
            "fee_reminder","en",prepared.components())).thenReturn(MetaWhatsAppCloudApi.SendResult.success("wamid-confirmed"));
        when(claims.transition(messageId,token,"SENT",null,"wamid-confirmed",null)).thenReturn(true);
        assertTrue(worker.runOnce());
        verify(claims).transition(messageId,token,"SENT",null,"wamid-confirmed",null);
    }

    @Test void retryableProviderResponseUsesBoundedRetryWait() {
        claimed();readyTwice();reserved();
        when(claims.isClaimCurrent(messageId,tenant,token)).thenReturn(true);
        when(provider.sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any()))
            .thenReturn(MetaWhatsAppCloudApi.SendResult.failure("retry",true,false,"429"));
        when(claims.transition(eq(messageId),eq(token),eq("RETRY_WAIT"),any(Instant.class),isNull(),eq("PROVIDER_RETRYABLE_FAILURE")))
            .thenReturn(true);
        assertTrue(worker.runOnce());
        verify(claims).transition(eq(messageId),eq(token),eq("RETRY_WAIT"),any(Instant.class),isNull(),eq("PROVIDER_RETRYABLE_FAILURE"));
    }

    @Test void ambiguousProviderOutcomeDeadLettersAndNeverRetries() {
        claimed();readyTwice();reserved();
        when(claims.isClaimCurrent(messageId,tenant,token)).thenReturn(true);
        when(provider.sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any()))
            .thenReturn(MetaWhatsAppCloudApi.SendResult.failure("ambiguous",false,true,null));
        when(claims.transition(messageId,token,"DEAD_LETTER",null,null,"PROVIDER_OUTCOME_AMBIGUOUS")).thenReturn(true);
        assertTrue(worker.runOnce());
        verify(claims).transition(messageId,token,"DEAD_LETTER",null,null,"PROVIDER_OUTCOME_AMBIGUOUS");
    }

    @Test void duplicateReservationDeadLettersForManualReview() {
        claimed();when(preparation.prepare(claim)).thenReturn(ready);
        when(rate.reserve(tenant,token)).thenReturn(new WhatsAppTenantRateLimitService.Reservation(
            WhatsAppTenantRateLimitService.Outcome.DUPLICATE,Instant.now(),null,1));
        when(claims.transition(messageId,token,"DEAD_LETTER",null,null,"DUPLICATE_RESERVATION_REQUIRES_REVIEW")).thenReturn(true);
        assertTrue(worker.runOnce());
        verify(provider,never()).sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any());
    }

    @Test void claimLostBeforeProviderCallSuppressesSend() {
        claimed();readyTwice();reserved();
        when(claims.isClaimCurrent(messageId,tenant,token)).thenReturn(false);
        assertFalse(worker.runOnce());
        verify(provider,never()).sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any());
        verify(claims,never()).transition(any(),any(),eq("SENT"),any(),any(),any());
    }
}
