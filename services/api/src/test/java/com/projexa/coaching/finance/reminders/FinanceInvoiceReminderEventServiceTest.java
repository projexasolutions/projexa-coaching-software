package com.projexa.coaching.finance.reminders;

import com.projexa.coaching.common.events.DomainEvent;
import com.projexa.coaching.common.events.DomainEventPublisher;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class FinanceInvoiceReminderEventServiceTest {
    private final JdbcTemplate db=mock(JdbcTemplate.class);
    private final DomainEventPublisher publisher=mock(DomainEventPublisher.class);
    private final FinanceInvoiceReminderEventService service=new FinanceInvoiceReminderEventService(db,publisher);
    private final UUID tenant=UUID.randomUUID(),invoice=UUID.randomUUID(),student=UUID.randomUUID();
    private final LocalDate due=LocalDate.of(2026,12,1);

    private FinanceInvoiceReminderEventService.ReminderRequest dueRequest() {
        return new FinanceInvoiceReminderEventService.ReminderRequest(tenant,invoice,student,"INV-1",
                new BigDecimal("500.00"),new BigDecimal("125.00"),new BigDecimal("375.00"),
                due,"DUE",0,due);
    }

    @Test void publishesFlatTenantScopedEventOnlyAfterLedgerInsert() {
        when(db.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(1);
        when(db.update(anyString(),any(Object[].class))).thenReturn(1);
        assertTrue(service.publishReminder(dueRequest()));
        var captor=org.mockito.ArgumentCaptor.forClass(DomainEvent.class);
        verify(publisher).publish(captor.capture());
        DomainEvent event=captor.getValue();
        assertEquals("finance.invoice.reminder_due",event.eventType());
        assertEquals(tenant,event.tenantId());
        assertEquals(invoice,event.aggregateId());
        assertEquals(invoice,((Map<?,?>)event.payload()).get("invoiceId"));
        assertEquals(new BigDecimal("375.00"),((Map<?,?>)event.payload()).get("remainingBalance"));
        assertFalse(((Map<?,?>)event.payload()).containsKey("phone"));
        verify(db).update(contains("on conflict(tenant_id,invoice_id,reminder_kind,reminder_date) do nothing"),any(Object[].class));
    }

    @Test void duplicateLedgerEntrySuppressesEvent() {
        when(db.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(1);
        when(db.update(anyString(),any(Object[].class))).thenReturn(0);
        assertFalse(service.publishReminder(dueRequest()));
        verify(publisher,never()).publish(any(DomainEvent.class));
    }

    @Test void noActiveRuleSuppressesEventAndLedger() {
        when(db.queryForObject(anyString(),eq(Integer.class),any(Object[].class))).thenReturn(0);
        assertFalse(service.publishReminder(dueRequest()));
        verify(db,never()).update(anyString(),any(Object[].class));
        verify(publisher,never()).publish(any(DomainEvent.class));
    }


    @Test void reminderLedgerAndOutboxPublicationUseOneSpringTransaction() throws Exception {
        var method=FinanceInvoiceReminderEventService.class.getMethod(
                "publishReminder", FinanceInvoiceReminderEventService.ReminderRequest.class);
        assertTrue(method.isAnnotationPresent(Transactional.class),
                "The reminder ledger insert and outbox publication must share a transaction");
    }

    @Test void invalidReminderOffsetIsRejectedBeforeDatabaseWrites() {
        var invalid=new FinanceInvoiceReminderEventService.ReminderRequest(tenant,invoice,student,"INV-1",
                new BigDecimal("500.00"),BigDecimal.ZERO,new BigDecimal("500.00"),
                due,"OVERDUE",2,due.plusDays(2));
        assertThrows(IllegalArgumentException.class,()->service.publishReminder(invalid));
        verify(db,never()).queryForObject(anyString(),eq(Integer.class),any(Object[].class));
        verify(publisher,never()).publish(any(DomainEvent.class));
    }
}
