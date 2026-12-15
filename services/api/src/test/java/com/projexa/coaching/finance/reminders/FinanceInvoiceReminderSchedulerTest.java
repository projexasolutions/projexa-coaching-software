package com.projexa.coaching.finance.reminders;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class FinanceInvoiceReminderSchedulerTest {
    private final JdbcTemplate db=mock(JdbcTemplate.class);
    private final FinanceInvoiceReminderEventService events=mock(FinanceInvoiceReminderEventService.class);
    private final UUID tenant=UUID.randomUUID();

    private FinanceInvoiceReminderScheduler at(Instant instant) {
        return new FinanceInvoiceReminderScheduler(db,events,Clock.fixed(instant,ZoneOffset.UTC));
    }

    @Test void emitsDueAndConfiguredOverdueOffsetsWithinTenantLocalWindow() {
        LocalDate today=LocalDate.of(2026,12,1);
        when(db.queryForList(anyString())).thenReturn(List.of(Map.of("id",tenant,"timezone","Asia/Kolkata")));
        when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(
                invoice(today,0),invoice(today.minusDays(1),1),invoice(today.minusDays(3),3),
                invoice(today.minusDays(7),7),invoice(today.minusDays(2),2)));
        when(events.publishReminder(any(FinanceInvoiceReminderEventService.ReminderRequest.class))).thenReturn(true);

        FinanceInvoiceReminderScheduler scheduler=at(Instant.parse("2026-12-01T03:35:00Z")); // 09:05 local
        assertEquals(4,scheduler.runOnce());
        var captor=org.mockito.ArgumentCaptor.forClass(FinanceInvoiceReminderEventService.ReminderRequest.class);
        verify(events,times(4)).publishReminder(captor.capture());
        assertEquals(List.of("DUE","OVERDUE","OVERDUE","OVERDUE"),
                captor.getAllValues().stream().map(FinanceInvoiceReminderEventService.ReminderRequest::reminderKind).toList());
        assertEquals(List.of(0,1,3,7),captor.getAllValues().stream().map(FinanceInvoiceReminderEventService.ReminderRequest::daysOverdue).toList());
    }

    @Test void doesNotQueryInvoicesBeforeLocalReminderWindow() {
        when(db.queryForList(anyString())).thenReturn(List.of(Map.of("id",tenant,"timezone","Asia/Kolkata")));
        assertEquals(0,at(Instant.parse("2026-12-01T03:25:00Z")).runOnce()); // 08:55 local
        verify(db,never()).queryForList(anyString(),any(Object[].class));
        verify(events,never()).publishReminder(any());
    }

    @Test void delayedPollStillEmitsWithinTenantLocalDay() {
        LocalDate today=LocalDate.of(2026,12,1);
        when(db.queryForList(anyString())).thenReturn(List.of(Map.of("id",tenant,"timezone","Asia/Kolkata")));
        when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(invoice(today,0)));
        when(events.publishReminder(any(FinanceInvoiceReminderEventService.ReminderRequest.class))).thenReturn(true);
        assertEquals(1,at(Instant.parse("2026-12-01T06:00:00Z")).runOnce()); // 11:30 local
        verify(events).publishReminder(any(FinanceInvoiceReminderEventService.ReminderRequest.class));
    }

    @Test void invalidTenantTimezoneIsSkipped() {
        when(db.queryForList(anyString())).thenReturn(List.of(Map.of("id",tenant,"timezone","Not/A_Zone")));
        assertEquals(0,at(Instant.parse("2026-12-01T03:35:00Z")).runOnce());
        verify(db,never()).queryForList(anyString(),any(Object[].class));
    }

    private Map<String,Object> invoice(LocalDate dueDate,int offset) {
        UUID invoice=UUID.randomUUID(),student=UUID.randomUUID();
        return Map.of("invoice_id",invoice,"student_id",student,"invoice_number","INV-"+offset,
                "amount",new BigDecimal("500.00"),"paid_amount",new BigDecimal("125.00"),
                "due_date",Date.valueOf(dueDate));
    }
}
