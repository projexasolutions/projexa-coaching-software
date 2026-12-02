package com.projexa.coaching.whatsapp;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

@Service
public class FinanceInvoiceReminderPreflightService {
    private static final String INVOICE_SQL = """
        select i.id,i.student_id,i.invoice_number,i.amount,i.paid_amount,i.due_date,i.status,
               s.first_name,s.last_name,s.admission_number,s.phone,s.status as student_status,
               t.timezone
        from invoices i
        join students s on s.id=i.student_id and s.tenant_id=i.tenant_id
        join tenants t on t.id=i.tenant_id
        where i.tenant_id=? and i.id=?
        """;
    private static final String PRIMARY_GUARDIAN_SQL = """
        select p.phone
        from student_parents sp
        join students s on s.id=sp.student_id and s.tenant_id=?
        join parents p on p.id=sp.parent_id and p.tenant_id=s.tenant_id
        where s.id=? and s.status='ACTIVE' and sp.is_primary=true
        """;

    private final JdbcTemplate db;
    private final Clock clock;

    @Autowired
    public FinanceInvoiceReminderPreflightService(JdbcTemplate db) {
        this(db, Clock.systemUTC());
    }

    FinanceInvoiceReminderPreflightService(JdbcTemplate db, Clock clock) {
        this.db=db;
        this.clock=clock;
    }

    public record Result(boolean allowed, String reasonCode, Map<String,String> parameters) {}

    /**
     * Revalidates invoice reminders against the current tenant/invoice/student/contact
     * snapshot and refreshes only explicitly supported invoice-derived variables.
     * This check is repeated by dispatch preparation; it does not hold an invoice lock
     * across the external provider call and therefore cannot eliminate that final race.
     */
    public Result revalidate(WhatsAppMessageClaimService.ClaimedMessage claim,
                            String recipient, Map<String,String> parameters) {
        if (claim==null || claim.tenantId()==null) return denied("FINANCE_CLAIM_REQUIRED");
        boolean anyMetadata=claim.invoiceId()!=null||claim.reminderKind()!=null
                ||claim.reminderDate()!=null||claim.daysOverdue()!=null;
        if (!anyMetadata) return ready(parameters);
        if (claim.invoiceId()==null||claim.reminderKind()==null||claim.reminderDate()==null
                ||claim.daysOverdue()==null) return denied("FINANCE_METADATA_INCOMPLETE");
        if (recipient==null||!recipient.matches("^\\+[1-9][0-9]{7,14}$")) return denied("INVALID_RECIPIENT");

        List<Map<String,Object>> rows=db.queryForList(INVOICE_SQL,claim.tenantId(),claim.invoiceId());
        if (rows.size()!=1) return denied("INVOICE_NOT_FOUND");
        Map<String,Object> invoice=rows.get(0);
        if (!"ACTIVE".equals(value(invoice,"student_status"))) return denied("STUDENT_INACTIVE");

        BigDecimal amount=decimal(invoice.get("amount"));
        BigDecimal paid=decimal(invoice.get("paid_amount"));
        BigDecimal balance=amount.subtract(paid);
        String status=value(invoice,"status");
        if (amount.signum()<=0||paid.signum()<0||paid.compareTo(amount)>=0||balance.signum()<=0
                ||!("UNPAID".equals(status)&&paid.signum()==0
                    ||"PARTIALLY_PAID".equals(status)&&paid.signum()>0)) {
            return denied("INVOICE_NOT_REMINDER_ELIGIBLE");
        }

        LocalDate dueDate=date(invoice.get("due_date"));
        ZoneId zone;
        try { zone=ZoneId.of(value(invoice,"timezone")); }
        catch (RuntimeException invalidTimezone) { return denied("TENANT_TIMEZONE_INVALID"); }
        LocalDate today=clock.instant().atZone(zone).toLocalDate();
        if (!today.equals(claim.reminderDate())) return denied("REMINDER_DATE_STALE");
        int actualOffset=(int)java.time.temporal.ChronoUnit.DAYS.between(dueDate,today);
        boolean due="DUE".equals(claim.reminderKind())&&actualOffset==0&&claim.daysOverdue()==0;
        boolean overdue="OVERDUE".equals(claim.reminderKind())
                &&Set.of(1,3,7).contains(actualOffset)&&claim.daysOverdue()==actualOffset;
        if (!due&&!overdue) return denied("REMINDER_OFFSET_STALE");

        if (!recipientMatches(claim.tenantId(),uuid(invoice.get("student_id")),value(invoice,"phone"),recipient)) {
            return denied("RECIPIENT_NO_LONGER_LINKED");
        }

        String firstName=value(invoice,"first_name");
        String lastName=value(invoice,"last_name");
        String fullName=(firstName+(lastName==null||lastName.isBlank()?"":" "+lastName)).trim();
        String invoiceNumber=value(invoice,"invoice_number");
        String admission=value(invoice,"admission_number");
        Map<String,String> live=new HashMap<>();
        live.put("invoice_number",invoiceNumber);
        live.put("amount",amount.toPlainString());
        live.put("invoice_amount",amount.toPlainString());
        live.put("invoice_total",amount.toPlainString());
        live.put("paid_amount",paid.toPlainString());
        live.put("amount_paid",paid.toPlainString());
        live.put("balance",balance.toPlainString());
        live.put("remaining_balance",balance.toPlainString());
        live.put("outstanding_balance",balance.toPlainString());
        live.put("due_date",dueDate.toString());
        live.put("invoice_due_date",dueDate.toString());
        live.put("reminder_date",today.toString());
        live.put("days_overdue",String.valueOf(actualOffset));
        live.put("student_name",fullName);
        live.put("first_name",firstName);
        live.put("student_first_name",firstName);
        live.put("last_name",lastName==null?"":lastName);
        live.put("student_last_name",lastName==null?"":lastName);
        live.put("admission_number",admission==null?"":admission);
        live.put("student_admission_number",admission==null?"":admission);

        Map<String,String> refreshed=new TreeMap<>();
        Map<String,String> original=parameters==null?Map.of():parameters;
        for (String key:original.keySet()) {
            String value=live.get(key);
            if (value==null) return denied("FINANCE_VARIABLE_UNSUPPORTED");
            refreshed.put(key,value);
        }
        return ready(refreshed);
    }

    private boolean recipientMatches(UUID tenant, UUID studentId, String studentPhone, String recipient) {
        if (recipient.equals(studentPhone)) return true;
        List<Map<String,Object>> guardians=db.queryForList(PRIMARY_GUARDIAN_SQL,tenant,studentId);
        return guardians.size()==1&&recipient.equals(value(guardians.get(0),"phone"));
    }

    private Result ready(Map<String,String> parameters) {
        return new Result(true,"READY",parameters==null?Map.of():new TreeMap<>(parameters));
    }
    private Result denied(String code) { return new Result(false,code,Map.of()); }
    private String value(Map<String,Object> row,String key) {
        Object v=row.get(key);return v==null?null:v.toString();
    }
    private UUID uuid(Object value) { return value instanceof UUID id?id:UUID.fromString(String.valueOf(value)); }
    private LocalDate date(Object value) {
        if(value instanceof LocalDate d)return d;
        if(value instanceof java.sql.Date d)return d.toLocalDate();
        return LocalDate.parse(String.valueOf(value));
    }
    private BigDecimal decimal(Object value) {
        return value instanceof BigDecimal b?b:new BigDecimal(String.valueOf(value));
    }
}