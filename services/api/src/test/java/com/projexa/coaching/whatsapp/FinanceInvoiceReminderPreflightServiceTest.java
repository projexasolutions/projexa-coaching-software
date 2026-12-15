package com.projexa.coaching.whatsapp;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class FinanceInvoiceReminderPreflightServiceTest {
    private static final Instant NOW=Instant.parse("2026-12-02T04:30:00Z");
    private final UUID tenant=UUID.randomUUID();
    private final UUID invoiceId=UUID.randomUUID();
    private final UUID studentId=UUID.randomUUID();
    private final JdbcTemplate db=mock(JdbcTemplate.class);
    private final FinanceInvoiceReminderPreflightService service=
        new FinanceInvoiceReminderPreflightService(db,Clock.fixed(NOW,ZoneOffset.UTC));
    private final String recipient="+919876543210";

    @Test void partialPaymentRefreshesReservedInvoiceVariables() {
        Map<String,Object> row=invoiceRow("PARTIALLY_PAID",new BigDecimal("250.00"),recipient);
        stubInvoice(row);
        Map<String,String> stale=Map.of("balance","old","invoice_number","old","student_name","old","due_date","old");
        var result=service.revalidate(claim("DUE",LocalDate.of(2026,12,2),0),recipient,stale);
        assertTrue(result.allowed(),result.reasonCode());
        assertEquals("750.00",result.parameters().get("balance"));
        assertEquals("INV-1",result.parameters().get("invoice_number"));
        assertEquals("Asha Patel",result.parameters().get("student_name"));
        assertEquals("2026-12-02",result.parameters().get("due_date"));
    }

    @Test void fullyPaidInvoiceIsSuppressed() {
        stubInvoice(invoiceRow("PAID",new BigDecimal("1000.00"),recipient));
        var result=service.revalidate(claim("DUE",LocalDate.of(2026,12,2),0),recipient,Map.of("balance","old"));
        assertFalse(result.allowed());
        assertEquals("INVOICE_NOT_REMINDER_ELIGIBLE",result.reasonCode());
    }

    @Test void wrongTenantOrMissingInvoiceIsSuppressed() {
        when(db.queryForList(contains("from invoices i"),any(Object[].class))).thenReturn(List.of());
        var result=service.revalidate(claim("DUE",LocalDate.of(2026,12,2),0),recipient,Map.of("balance","old"));
        assertFalse(result.allowed());
        assertEquals("INVOICE_NOT_FOUND",result.reasonCode());
    }

    @Test void staleReminderDateAndOffsetAreSuppressed() {
        stubInvoice(invoiceRow("UNPAID",BigDecimal.ZERO,recipient));
        var staleDate=service.revalidate(claim("DUE",LocalDate.of(2026,12,1),0),recipient,Map.of("balance","old"));
        assertFalse(staleDate.allowed());
        assertEquals("REMINDER_DATE_STALE",staleDate.reasonCode());

        var staleOffset=service.revalidate(claim("OVERDUE",LocalDate.of(2026,12,2),1),recipient,Map.of("balance","old"));
        assertFalse(staleOffset.allowed());
        assertEquals("REMINDER_OFFSET_STALE",staleOffset.reasonCode());
    }

    @Test void onlyCurrentlyLinkedPrimaryGuardianMayReceiveInvoiceReminder() {
        String guardian="+919876543211";
        Map<String,Object> row=invoiceRow("UNPAID",BigDecimal.ZERO,"+919876543210");
        stubInvoice(row);
        when(db.queryForList(contains("select p.phone"),any(Object[].class)))
            .thenReturn(List.of(Map.of("phone",guardian)));
        var result=service.revalidate(claim("DUE",LocalDate.of(2026,12,2),0),guardian,Map.of("balance","old"));
        assertTrue(result.allowed(),result.reasonCode());
    }

    @Test void unsupportedTemplateVariableFailsClosed() {
        stubInvoice(invoiceRow("UNPAID",BigDecimal.ZERO,recipient));
        var result=service.revalidate(claim("DUE",LocalDate.of(2026,12,2),0),recipient,Map.of("payment_url","old"));
        assertFalse(result.allowed());
        assertEquals("FINANCE_VARIABLE_UNSUPPORTED",result.reasonCode());
    }

    private void stubInvoice(Map<String,Object> row) {
        when(db.queryForList(contains("from invoices i"),any(Object[].class))).thenReturn(List.of(row));
    }
    private Map<String,Object> invoiceRow(String status,BigDecimal paid,String phone) {
        Map<String,Object> row=new HashMap<>();
        row.put("id",invoiceId);row.put("student_id",studentId);row.put("invoice_number","INV-1");
        row.put("amount",new BigDecimal("1000.00"));row.put("paid_amount",paid);
        row.put("due_date",LocalDate.of(2026,12,2));row.put("status",status);
        row.put("first_name","Asha");row.put("last_name","Patel");row.put("admission_number","A-1");
        row.put("phone",phone);row.put("student_status","ACTIVE");row.put("timezone","Asia/Kolkata");
        return row;
    }
    private WhatsAppMessageClaimService.ClaimedMessage claim(String kind,LocalDate reminderDate,int offset) {
        return new WhatsAppMessageClaimService.ClaimedMessage(UUID.randomUUID(),tenant,null,null,null,
            "fee_reminder","en",null,null,1,UUID.randomUUID(),invoiceId,kind,reminderDate,offset);
    }
}