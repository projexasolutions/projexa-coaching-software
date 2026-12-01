package com.projexa.coaching.whatsapp;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class WhatsAppMessageClaimServiceTest {
    @Test void claimReturnsInvoiceReminderMetadataWhenPresent() {
        JdbcTemplate db=mock(JdbcTemplate.class);
        UUID id=UUID.randomUUID(),tenant=UUID.randomUUID(),invoice=UUID.randomUUID();
        when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(Map.of(
            "id",id,"tenant_id",tenant,"recipient_e164","+919876543210","recipient_hash","hash",
            "recipient_ciphertext","cipher","template_name","fee_reminder","template_language","en",
            "parameters_ciphertext","params","parameters_digest","digest","attempt_count",1,
            "invoice_id",invoice,"reminder_kind","OVERDUE","reminder_date",Date.valueOf("2026-12-01"),
            "days_overdue",3)));
        var claim=new WhatsAppMessageClaimService(db).claimNext().orElseThrow();
        assertEquals(invoice,claim.invoiceId());
        assertEquals("OVERDUE",claim.reminderKind());
        assertEquals(java.time.LocalDate.of(2026,12,1),claim.reminderDate());
        assertEquals(3,claim.daysOverdue());
    }
}
