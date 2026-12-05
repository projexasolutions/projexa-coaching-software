package com.projexa.coaching.homework.reminders;

import com.projexa.coaching.common.events.DomainEvent;
import com.projexa.coaching.common.events.DomainEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class HomeworkReminderEventService {
    public static final String EVENT_TYPE = "homework.assignment.due_soon";

    private static final String ACTIVE_RULE_SQL = """
        select exists(
            select 1
            from automation_rules r
            join automation_actions a on a.rule_id=r.id
            where r.tenant_id=? and r.active=true and r.trigger_event=?
              and a.action_type='SEND_WHATSAPP_TEMPLATE'
        )
        """;
    private static final String ASSIGNMENT_LOCK_SQL = """
        select a.id
        from assignments a
        join batches b on b.id=a.batch_id and b.tenant_id=a.tenant_id
        where a.tenant_id=? and a.id=? and a.batch_id=? and a.due_at=?
          and a.due_at>? and b.status='ACTIVE'
        for share of a,b
        """;
    private static final String ENROLLMENT_LOCK_SQL = """
        select st.id
        from students st
        join enrollments e on e.student_id=st.id and e.tenant_id=st.tenant_id
        where st.tenant_id=? and st.id=? and st.status='ACTIVE'
          and e.batch_id=? and e.status='ACTIVE'
        for share of st,e
        """;
    private static final String SUBMISSION_LOCK_SQL = """
        select status from assignment_submissions
        where tenant_id=? and assignment_id=? and student_id=?
        for share
        """;
    private static final String LEDGER_INSERT_SQL = """
        insert into homework_reminder_events(
            event_id,tenant_id,assignment_id,batch_id,student_id,
            reminder_offset_minutes,assignment_due_at
        ) values(?,?,?,?,?,?,?)
        on conflict(tenant_id,assignment_id,batch_id,student_id,
                    reminder_offset_minutes,assignment_due_at) do nothing
        """;

    private final JdbcTemplate db;
    private final DomainEventPublisher events;

    public HomeworkReminderEventService(JdbcTemplate db, DomainEventPublisher events) {
        this.db=db;
        this.events=events;
    }

    public record ReminderRequest(
            UUID tenantId,
            UUID assignmentId,
            UUID batchId,
            UUID studentId,
            LocalDateTime assignmentDueAt,
            int reminderOffsetMinutes,
            LocalDateTime scheduledAt) {}

    @Transactional
    public boolean publishReminder(ReminderRequest request) {
        validate(request);
        Boolean activeRule=db.queryForObject(ACTIVE_RULE_SQL,Boolean.class,
                request.tenantId(),EVENT_TYPE);
        if(!Boolean.TRUE.equals(activeRule)) return false;

        List<UUID> assignment=db.queryForList(ASSIGNMENT_LOCK_SQL,UUID.class,
                request.tenantId(),request.assignmentId(),request.batchId(),
                request.assignmentDueAt(),request.scheduledAt());
        if(assignment.isEmpty()) return false;

        List<UUID> eligible=db.queryForList(ENROLLMENT_LOCK_SQL,UUID.class,
                request.tenantId(),request.studentId(),request.batchId());
        if(eligible.isEmpty()) return false;

        List<Map<String,Object>> submissions=db.queryForList(SUBMISSION_LOCK_SQL,
                request.tenantId(),request.assignmentId(),request.studentId());
        if(!submissions.isEmpty()
                && !"PENDING".equals(String.valueOf(submissions.get(0).get("status")))) return false;

        UUID eventId=UUID.randomUUID();
        int inserted=db.update(LEDGER_INSERT_SQL,eventId,request.tenantId(),
                request.assignmentId(),request.batchId(),request.studentId(),
                request.reminderOffsetMinutes(),request.assignmentDueAt());
        if(inserted!=1) return false;

        Map<String,Object> payload=new LinkedHashMap<>();
        payload.put("assignmentId",request.assignmentId());
        payload.put("batchId",request.batchId());
        payload.put("studentId",request.studentId());
        payload.put("dueAt",request.assignmentDueAt().toString());
        payload.put("reminderOffsetMinutes",request.reminderOffsetMinutes());
        payload.put("scheduledAt",request.scheduledAt().toString());
        payload.put("_automationCooldownKey",request.studentId().toString());
        events.publish(new DomainEvent(eventId.toString(),request.tenantId(),
                "HOMEWORK_ASSIGNMENT",EVENT_TYPE,request.assignmentId(),payload));
        return true;
    }

    private void validate(ReminderRequest request) {
        if(request==null || request.tenantId()==null || request.assignmentId()==null
                || request.batchId()==null || request.studentId()==null
                || request.assignmentDueAt()==null || request.scheduledAt()==null
                || request.reminderOffsetMinutes()<1 || request.reminderOffsetMinutes()>10080
                || !request.assignmentDueAt().isAfter(request.scheduledAt())
                || request.assignmentDueAt().isAfter(
                    request.scheduledAt().plusMinutes(request.reminderOffsetMinutes()))) {
            throw new IllegalArgumentException("Homework reminder snapshot is invalid");
        }
    }
}
