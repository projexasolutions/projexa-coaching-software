package com.projexa.coaching.homework.reminders;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class HomeworkDueSoonScheduler {
    private static final Logger log=LoggerFactory.getLogger(HomeworkDueSoonScheduler.class);
    private static final String TENANTS_SQL=
            "select id,timezone from tenants where status='ACTIVE' order by id";
    private static final String ACTIVE_RULE_SQL="""
        select exists(
            select 1 from automation_rules r
            join automation_actions a on a.rule_id=r.id
            where r.tenant_id=? and r.active=true and r.trigger_event=?
              and a.action_type='SEND_WHATSAPP_TEMPLATE'
        )
        """;
    private static final String CANDIDATES_SQL="""
        select distinct a.id assignment_id,a.batch_id,a.due_at,st.id student_id
        from assignments a
        join batches b on b.id=a.batch_id and b.tenant_id=a.tenant_id
        join enrollments e on e.tenant_id=a.tenant_id and e.batch_id=a.batch_id and e.status='ACTIVE'
        join students st on st.id=e.student_id and st.tenant_id=e.tenant_id and st.status='ACTIVE'
        where a.tenant_id=? and b.status='ACTIVE'
          and a.due_at>? and a.due_at<=?
          and not exists(
              select 1 from homework_reminder_events h
              where h.tenant_id=a.tenant_id and h.assignment_id=a.id
                and h.batch_id=a.batch_id and h.student_id=st.id
                and h.reminder_offset_minutes=? and h.assignment_due_at=a.due_at
          )
          and not exists(
              select 1 from assignment_submissions s
              where s.tenant_id=a.tenant_id and s.assignment_id=a.id
                and s.student_id=st.id and s.status in ('SUBMITTED','GRADED','LATE')
          )
        order by a.due_at,a.id,st.id
        limit 500
        """;
    private static final LocalTime SEND_WINDOW_START=LocalTime.of(9,0);
    private static final LocalTime SEND_WINDOW_END=LocalTime.of(20,0);

    private final JdbcTemplate db;
    private final HomeworkReminderEventService events;
    private final boolean remindersEnabled;
    private final boolean dispatchEnabled;
    private final int leadTimeMinutes;
    private final Clock clock;

    @Autowired
    public HomeworkDueSoonScheduler(
            JdbcTemplate db,
            HomeworkReminderEventService events,
            @Value("${app.homework.reminders.enabled:false}") boolean remindersEnabled,
            @Value("${app.whatsapp.dispatch.enabled:false}") boolean dispatchEnabled,
            @Value("${app.homework.reminders.lead-time-minutes:1440}") int leadTimeMinutes) {
        this(db,events,remindersEnabled,dispatchEnabled,leadTimeMinutes,Clock.systemUTC());
    }

    HomeworkDueSoonScheduler(JdbcTemplate db,HomeworkReminderEventService events,
            boolean remindersEnabled,boolean dispatchEnabled,int leadTimeMinutes,Clock clock) {
        if(leadTimeMinutes<1 || leadTimeMinutes>10080)
            throw new IllegalArgumentException("Homework reminder lead time must be between 1 and 10080 minutes");
        this.db=db;
        this.events=events;
        this.remindersEnabled=remindersEnabled;
        this.dispatchEnabled=dispatchEnabled;
        this.leadTimeMinutes=leadTimeMinutes;
        this.clock=clock;
    }

    @Scheduled(fixedDelayString="${app.homework.reminders.poll-ms:300000}")
    public void scheduledTick() {
        runOnce();
    }

    public int runOnce() {
        if(!remindersEnabled || !dispatchEnabled) return 0;
        List<Map<String,Object>> tenants=db.queryForList(TENANTS_SQL);
        int published=0;
        for(Map<String,Object> tenantRow:tenants) {
            UUID tenantId=uuid(tenantRow.get("id"));
            ZoneId zone;
            try {
                zone=ZoneId.of(String.valueOf(tenantRow.get("timezone")));
            } catch(DateTimeException invalidZone) {
                log.warn("Skipping homework reminder tenant {} with invalid timezone",tenantId);
                continue;
            }
            LocalDateTime localNow=LocalDateTime.ofInstant(clock.instant(),zone);
            LocalTime localTime=localNow.toLocalTime();
            if(localTime.isBefore(SEND_WINDOW_START) || !localTime.isBefore(SEND_WINDOW_END)) continue;

            try {
                Boolean hasWhatsAppRule=db.queryForObject(ACTIVE_RULE_SQL,Boolean.class,
                        tenantId,HomeworkReminderEventService.EVENT_TYPE);
                if(!Boolean.TRUE.equals(hasWhatsAppRule)) continue;
                LocalDateTime horizon=localNow.plusMinutes(leadTimeMinutes);
                List<Map<String,Object>> candidates=db.queryForList(CANDIDATES_SQL,
                        tenantId,localNow,horizon,leadTimeMinutes);
                for(Map<String,Object> row:candidates) {
                    UUID assignmentId=uuid(row.get("assignment_id"));
                    UUID batchId=uuid(row.get("batch_id"));
                    UUID studentId=uuid(row.get("student_id"));
                    LocalDateTime dueAt=localDateTime(row.get("due_at"));
                    HomeworkReminderEventService.ReminderRequest request=
                            new HomeworkReminderEventService.ReminderRequest(
                                tenantId,assignmentId,batchId,studentId,dueAt,
                                leadTimeMinutes,localNow);
                    try {
                        if(events.publishReminder(request)) published++;
                    } catch(RuntimeException failure) {
                        log.error("Homework reminder event failed for tenant {} assignment {} student {} ({})",
                                tenantId,assignmentId,studentId,failure.getClass().getSimpleName(),failure);
                    }
                }
            } catch(RuntimeException failure) {
                log.error("Homework reminder scheduler failed for tenant {} ({})",
                        tenantId,failure.getClass().getSimpleName(),failure);
            }
        }
        return published;
    }

    private UUID uuid(Object value) {
        return value instanceof UUID id?id:UUID.fromString(String.valueOf(value));
    }

    private LocalDateTime localDateTime(Object value) {
        if(value instanceof LocalDateTime dateTime) return dateTime;
        if(value instanceof Timestamp timestamp) return timestamp.toLocalDateTime();
        return LocalDateTime.parse(String.valueOf(value));
    }
}
