package com.projexa.coaching.whatsapp;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WhatsAppDispatchWorkerFinanceTest {
    private final WhatsAppMessageClaimService claims=mock(WhatsAppMessageClaimService.class);
    private final WhatsAppDispatchPreparationService preparation=mock(WhatsAppDispatchPreparationService.class);
    private final WhatsAppTenantRateLimitService rate=mock(WhatsAppTenantRateLimitService.class);
    private final MetaWhatsAppCloudApi provider=mock(MetaWhatsAppCloudApi.class);
    private final FinanceInvoiceReminderFinalSendService finalSend=mock(FinanceInvoiceReminderFinalSendService.class);
    private final UUID tenant=UUID.randomUUID(),messageId=UUID.randomUUID(),token=UUID.randomUUID(),invoice=UUID.randomUUID();
    private final WhatsAppMessageClaimService.ClaimedMessage claim=
        new WhatsAppMessageClaimService.ClaimedMessage(messageId,tenant,null,"hash","cipher",
            "fee_reminder","en","params","digest",1,token,invoice,"DUE",LocalDate.now(),0);
    private final WhatsAppDispatchPreparationService.PreparedDispatch prepared=
        new WhatsAppDispatchPreparationService.PreparedDispatch(messageId,tenant,"12345678901",
            "v27.0","token","+919876543210","fee_reminder","en",new ObjectMapper().createArrayNode());
    private final WhatsAppDispatchWorker worker=
        new WhatsAppDispatchWorker(claims,preparation,rate,provider,finalSend,true);

    private void claimed() {
        when(claims.claimNext()).thenReturn(Optional.of(claim));
        when(preparation.prepare(claim)).thenReturn(
            new WhatsAppDispatchPreparationService.PreparationResult(prepared,"READY"));
    }

    @Test void financeReminderUsesLockedBoundaryAndPersistsConfirmedProviderId() {
        claimed();
        when(finalSend.sendAny(claim)).thenReturn(FinanceInvoiceReminderFinalSendService.Result.provider(
            MetaWhatsAppCloudApi.SendResult.success("wamid-finance")));
        when(claims.transition(messageId,token,"SENT",null,"wamid-finance",null)).thenReturn(true);

        assertTrue(worker.runOnce());

        verify(finalSend).sendAny(claim);
        verify(rate,never()).reserve(any(),any());
        verify(provider,never()).sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any());
        verify(claims).transition(messageId,token,"SENT",null,"wamid-finance",null);
    }

    @Test void invoiceLockTimeoutDefersWithoutConsumingAttemptOrCallingProvider() {
        claimed();
        when(finalSend.sendAny(claim)).thenThrow(new FinanceInvoiceReminderFinalSendService.InvoiceLockTimeoutException());
        when(claims.deferFinalSendLockContention(eq(messageId),eq(tenant),eq(token),any(Instant.class))).thenReturn(true);

        assertTrue(worker.runOnce());

        verify(claims).deferFinalSendLockContention(eq(messageId),eq(tenant),eq(token),any(Instant.class));
        verify(rate,never()).reserve(any(),any());
        verify(provider,never()).sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any());
        verify(claims,never()).transition(eq(messageId),eq(token),eq("SENT"),any(),any(),any());
    }

    @Test void nonFinanceMessageUsesTheSameFinalSendBoundary() {
        var nonFinance=new WhatsAppMessageClaimService.ClaimedMessage(messageId,tenant,null,"hash","cipher",
            "attendance_absent","en","params","digest",1,token);
        when(claims.claimNext()).thenReturn(Optional.of(nonFinance));
        when(preparation.prepare(nonFinance)).thenReturn(
            new WhatsAppDispatchPreparationService.PreparationResult(prepared,"READY"));
        when(finalSend.sendAny(nonFinance)).thenReturn(FinanceInvoiceReminderFinalSendService.Result.provider(
            MetaWhatsAppCloudApi.SendResult.success("wamid-attendance")));
        when(claims.transition(messageId,token,"SENT",null,"wamid-attendance",null)).thenReturn(true);

        assertTrue(worker.runOnce());

        verify(finalSend).sendAny(nonFinance);
        verify(rate,never()).reserve(any(),any());
        verify(provider,never()).sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any());
        verify(claims).transition(messageId,token,"SENT",null,"wamid-attendance",null);
    }

    @Test void paidInvoiceDenialCancelsRatherThanFailsFinanceReminder() {
        claimed();
        when(finalSend.sendAny(claim)).thenReturn(FinanceInvoiceReminderFinalSendService.Result.denied(
            "INVOICE_NOT_REMINDER_ELIGIBLE"));
        when(claims.transition(messageId,token,"CANCELLED",null,null,
            "INVOICE_NOT_REMINDER_ELIGIBLE")).thenReturn(true);

        assertTrue(worker.runOnce());

        verify(claims).transition(messageId,token,"CANCELLED",null,null,
            "INVOICE_NOT_REMINDER_ELIGIBLE");
        verify(provider,never()).sendTemplate(anyString(),anyString(),anyString(),anyString(),anyString(),anyString(),any());
    }
}
