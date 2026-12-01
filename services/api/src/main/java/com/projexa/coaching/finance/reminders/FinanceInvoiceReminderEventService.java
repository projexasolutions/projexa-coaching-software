package com.projexa.coaching.finance.reminders;

import com.projexa.coaching.common.events.DomainEvent;
import com.projexa.coaching.common.events.DomainEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class FinanceInvoiceReminderEventService {
    private final JdbcTemplate db;
    private final DomainEventPublisher events;

    public FinanceInvoiceReminderEventService(JdbcTemplate db, DomainEventPublisher events) {
        this.db = db;
        this.events = events;
    }

    public record ReminderRequest(UUID tenantId, UUID invoiceId, UUID studentId, String invoiceNumber,
            BigDecimal amount, BigDecimal paidAmount, BigDecimal remainingBalance, LocalDate dueDate,
            String reminderKind, int daysOverdue, LocalDate reminderDate) {}

    @Transactional
    @Transactional
    public boolean publishReminder(ReminderRequest request) {
        validate(request);
        String eventType = "DUE".equals(request.reminderKind())
                ? "finance.invoice.reminder_due" : "finance.invoice.reminder_overdue";
        Integer activeRules = db.queryForObject(
                "select count(*) from automation_rules where tenant_id=? and active=true and trigger_event=?",
                Integer.class, request.tenantId(), eventType);
        if (activeRules == null || activeRules == 0) return false;

        UUID eventId = UUID.randomUUID();
        int inserted = db.update("""
                insert into finance_invoice_reminder_events(
                    event_id,tenant_id,invoice_id,reminder_kind,reminder_date,days_overdue)
                values(?,?,?,?,?,?)
                on conflict(tenant_id,invoice_id,reminder_kind,reminder_date) do nothing
                """, eventId, request.tenantId(), request.invoiceId(), request.reminderKind(),
                request.reminderDate(), request.daysOverdue());
        if (inserted != 1) return false;

        Map<String,Object> payload = new LinkedHashMap<>();
        payload.put("invoiceId", request.invoiceId());
        payload.put("studentId", request.studentId());
        payload.put("invoiceNumber", request.invoiceNumber());
        payload.put("amount", request.amount());
        payload.put("paidAmount", request.paidAmount());
        payload.put("remainingBalance", request.remainingBalance());
        payload.put("dueDate", request.dueDate().toString());
        payload.put("reminderKind", request.reminderKind());
        payload.put("daysOverdue", request.daysOverdue());
        payload.put("reminderDate", request.reminderDate().toString());
        events.publish(new DomainEvent(eventId.toString(), request.tenantId(), "INVOICE",
                eventType, request.invoiceId(), payload));
        return true;
    }

    private void validate(ReminderRequest request) {
        if (request == null || request.tenantId() == null || request.invoiceId() == null
                || request.studentId() == null || request.dueDate() == null
                || request.reminderDate() == null || request.amount() == null
                || request.paidAmount() == null || request.remainingBalance() == null
                || request.remainingBalance().signum() <= 0
                || request.amount().signum() <= 0 || request.paidAmount().signum() < 0
                || request.reminderKind() == null) {
            throw new IllegalArgumentException("Invoice reminder data is invalid");
        }
        boolean due = "DUE".equals(request.reminderKind()) && request.daysOverdue() == 0;
        boolean overdue = "OVERDUE".equals(request.reminderKind())
                && java.util.Set.of(1,3,7).contains(request.daysOverdue());
        if (!due && !overdue) throw new IllegalArgumentException("Reminder kind or overdue offset is invalid");
        if (request.remainingBalance().compareTo(request.amount().subtract(request.paidAmount())) != 0) {
            throw new IllegalArgumentException("Invoice reminder balance is inconsistent");
        }
    }
}
