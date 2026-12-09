package com.projexa.coaching.finance.reminders;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class FinanceInvoiceReminderScheduler {
    private static final String TENANTS_SQL = "select id,timezone from tenants where status='ACTIVE'";
    private static final String CANDIDATES_SQL = """
        select i.id invoice_id,i.student_id,i.invoice_number,i.amount,i.paid_amount,i.due_date
        from invoices i
        join students s on s.id=i.student_id and s.tenant_id=i.tenant_id
        where i.tenant_id=? and i.due_date in (?,?,?,?)
          and i.status in ('UNPAID','PARTIALLY_PAID')
          and i.paid_amount<i.amount and s.status='ACTIVE'
        order by i.due_date,i.id
        """;
    private static final Set<Integer> OVERDUE_OFFSETS = Set.of(1,3,7);

    private final JdbcTemplate db;
    private final FinanceInvoiceReminderEventService events;
    private final Clock clock;

    @Autowired
    public FinanceInvoiceReminderScheduler(JdbcTemplate db, FinanceInvoiceReminderEventService events) {
        this(db, events, Clock.systemUTC());
    }

    FinanceInvoiceReminderScheduler(JdbcTemplate db, FinanceInvoiceReminderEventService events, Clock clock) {
        this.db=db;
        this.events=events;
        this.clock=clock;
    }

    @Scheduled(fixedDelay=300000)
    public void scheduledTick() {
        runOnce();
    }

    /** Starts processing at 09:00 tenant-local time and catches up on later polls that day. Ledger uniqueness makes repeated ticks safe. */
    public int runOnce() {
        List<Map<String,Object>> tenants=db.queryForList(TENANTS_SQL);
        int published=0;
        for (Map<String,Object> tenantRow:tenants) {
            UUID tenantId=uuid(tenantRow.get("id"));
            String timezone=String.valueOf(tenantRow.get("timezone"));
            ZoneId zone;
            try { zone=ZoneId.of(timezone); }
            catch (RuntimeException invalidTimezone) { continue; }
            ZonedDateTime localNow=clock.instant().atZone(zone);
            if (localNow.getHour()<9) continue;
            LocalDate today=localNow.toLocalDate();
            List<Map<String,Object>> candidates=db.queryForList(CANDIDATES_SQL,tenantId,
                    today,today.minusDays(1),today.minusDays(3),today.minusDays(7));
            for (Map<String,Object> row:candidates) {
                LocalDate dueDate=date(row.get("due_date"));
                int daysOverdue=(int)ChronoUnit.DAYS.between(dueDate,today);
                String kind;
                if (daysOverdue==0) kind="DUE";
                else if (OVERDUE_OFFSETS.contains(daysOverdue)) kind="OVERDUE";
                else continue;
                BigDecimal amount=decimal(row.get("amount"));
                BigDecimal paid=decimal(row.get("paid_amount"));
                BigDecimal remaining=amount.subtract(paid);
                if (remaining.signum()<=0) continue;
                FinanceInvoiceReminderEventService.ReminderRequest request=
                        new FinanceInvoiceReminderEventService.ReminderRequest(
                        tenantId,uuid(row.get("invoice_id")),uuid(row.get("student_id")),
                        String.valueOf(row.get("invoice_number")),amount,paid,remaining,dueDate,
                        kind,daysOverdue,today);
                if (events.publishReminder(request)) published++;
            }
        }
        return published;
    }

    private UUID uuid(Object value) { return value instanceof UUID id?id:UUID.fromString(String.valueOf(value)); }
    private LocalDate date(Object value) {
        if (value instanceof LocalDate d) return d;
        if (value instanceof java.sql.Date d) return d.toLocalDate();
        return LocalDate.parse(String.valueOf(value));
    }
    private BigDecimal decimal(Object value) { return value instanceof BigDecimal b?b:new BigDecimal(String.valueOf(value)); }
}
