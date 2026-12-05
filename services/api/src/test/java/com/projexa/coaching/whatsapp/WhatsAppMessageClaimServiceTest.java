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
        Map<String,Object> row = new java.util.LinkedHashMap<>();
        row.put("id",id); row.put("tenant_id",tenant); row.put("recipient_e164","+919876543210");
        row.put("recipient_hash","hash"); row.put("recipient_ciphertext","cipher");
        row.put("template_name","fee_reminder"); row.put("template_language","en");
        row.put("parameters_ciphertext","params"); row.put("parameters_digest","digest");
        row.put("attempt_count",1); row.put("invoice_id",invoice);
        row.put("reminder_kind","OVERDUE"); row.put("reminder_date",Date.valueOf("2026-12-01"));
        row.put("days_overdue",3);
        when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(row));
        var claim=new WhatsAppMessageClaimService(db).claimNext().orElseThrow();
        assertEquals(invoice,claim.invoiceId());
        assertEquals("OVERDUE",claim.reminderKind());
        assertEquals(java.time.LocalDate.of(2026,12,1),claim.reminderDate());
        assertEquals(3,claim.daysOverdue());
    }
}
