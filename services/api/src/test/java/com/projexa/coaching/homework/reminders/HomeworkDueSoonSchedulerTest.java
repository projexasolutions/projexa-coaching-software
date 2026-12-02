package com.projexa.coaching.homework.reminders;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class HomeworkDueSoonSchedulerTest {
    private final JdbcTemplate db=mock(JdbcTemplate.class);
    private final HomeworkReminderEventService events=mock(HomeworkReminderEventService.class);
    private final UUID tenant=UUID.randomUUID();
    private final UUID assignment=UUID.randomUUID();
    private final UUID batch=UUID.randomUUID();
    private final UUID student=UUID.randomUUID();

    private HomeworkDueSoonScheduler at(Instant instant,boolean remindersEnabled,
            boolean dispatchEnabled,int leadTimeMinutes) {
        return new HomeworkDueSoonScheduler(db,events,remindersEnabled,dispatchEnabled,
                leadTimeMinutes,Clock.fixed(instant,ZoneOffset.UTC));
    }

    @Test void bothFeatureGatesMustBeEnabledBeforeDatabaseAccess() {
        assertEquals(0,at(Instant.parse("2026-12-02T04:00:00Z"),true,false,1440).runOnce());
        assertEquals(0,at(Instant.parse("2026-12-02T04:00:00Z"),false,true,1440).runOnce());
        verifyNoInteractions(db,events);
    }

    @Test void publishesOnlyActiveTenantCandidatesInsideLocalSendWindow() {
        LocalDateTime now=LocalDateTime.of(2026,12,2,9,30);
        LocalDateTime dueAt=LocalDateTime.of(2026,12,3,8,0);
        when(db.queryForList(anyString())).thenReturn(List.of(
                Map.of("id",tenant,"timezone","Asia/Kolkata")));
        when(db.queryForObject(contains("automation_rules"),eq(Boolean.class),any(Object[].class)))
                .thenReturn(true);
        when(db.queryForList(contains("from assignments a"),any(Object[].class))).thenReturn(List.of(
                Map.of("assignment_id",assignment,"batch_id",batch,"student_id",student,
                        "due_at",Timestamp.valueOf(dueAt))));
        when(events.publishReminder(any(HomeworkReminderEventService.ReminderRequest.class))).thenReturn(true);

        assertEquals(1,at(Instant.parse("2026-12-02T04:00:00Z"),true,true,1440).runOnce());
        var captor=org.mockito.ArgumentCaptor.forClass(HomeworkReminderEventService.ReminderRequest.class);
        verify(events).publishReminder(captor.capture());
        assertEquals(now,captor.getValue().scheduledAt());
        assertEquals(dueAt,captor.getValue().assignmentDueAt());
        assertEquals(1440,captor.getValue().reminderOffsetMinutes());
    }

    @Test void delayedTickCatchesAnAssignmentStillFutureWithinLeadWindow() {
        LocalDateTime now=LocalDateTime.of(2026,12,2,11,30);
        LocalDateTime dueAt=LocalDateTime.of(2026,12,2,18,0);
        when(db.queryForList(anyString())).thenReturn(List.of(
                Map.of("id",tenant,"timezone","Asia/Kolkata")));
        when(db.queryForObject(contains("automation_rules"),eq(Boolean.class),any(Object[].class)))
                .thenReturn(true);
        when(db.queryForList(contains("from assignments a"),any(Object[].class))).thenReturn(List.of(
                Map.of("assignment_id",assignment,"batch_id",batch,"student_id",student,
                        "due_at",Timestamp.valueOf(dueAt))));
        when(events.publishReminder(any(HomeworkReminderEventService.ReminderRequest.class))).thenReturn(true);

        assertEquals(1,at(Instant.parse("2026-12-02T06:00:00Z"),true,true,1440).runOnce());
        verify(events).publishReminder(argThat(request ->
                request.assignmentDueAt().equals(dueAt) && request.scheduledAt().equals(now)));
    }

    @Test void skipsTenantsOutsideNineToTwentyLocalWindow() {
        when(db.queryForList(anyString())).thenReturn(List.of(
                Map.of("id",tenant,"timezone","Asia/Kolkata")));
        assertEquals(0,at(Instant.parse("2026-12-02T03:29:00Z"),true,true,1440).runOnce()); // 08:59
        assertEquals(0,at(Instant.parse("2026-12-02T14:30:00Z"),true,true,1440).runOnce()); // 20:00
        verify(db,never()).queryForObject(anyString(),eq(Boolean.class),any(Object[].class));
        verify(events,never()).publishReminder(any());
    }

    @Test void invalidTenantTimezoneDoesNotStopOtherTenants() {
        UUID secondTenant=UUID.randomUUID();
        when(db.queryForList(anyString())).thenReturn(List.of(
                Map.of("id",tenant,"timezone","Not/A_Zone"),
                Map.of("id",secondTenant,"timezone","Asia/Kolkata")));
        when(db.queryForObject(contains("automation_rules"),eq(Boolean.class),any(Object[].class)))
                .thenReturn(false);
        assertEquals(0,at(Instant.parse("2026-12-02T04:00:00Z"),true,true,1440).runOnce());
        verify(db).queryForObject(contains("automation_rules"),eq(Boolean.class),
                eq(secondTenant),eq(HomeworkReminderEventService.EVENT_TYPE));
    }

    @Test void daylightSavingGapUsesTenantLocalWallClockAndSkipsPastLocalDueTime() {
        when(db.queryForList(anyString())).thenReturn(List.of(
                Map.of("id",tenant,"timezone","America/New_York")));
        when(db.queryForObject(contains("automation_rules"),eq(Boolean.class),any(Object[].class)))
                .thenReturn(true);
        when(db.queryForList(contains("from assignments a"),any(Object[].class))).thenReturn(List.of());
        Instant afterSpringGap=Instant.parse("2026-03-08T13:00:00Z"); // 09:00 after the 02:00 gap; send window is open
        assertEquals(0,at(afterSpringGap,true,true,1440).runOnce());
        var args=org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(db).queryForList(contains("from assignments a"),args.capture());
        assertEquals(LocalDateTime.of(2026,3,8,9,0),args.getValue()[1]);
    }

    @Test void rejectsInvalidLeadTimeAtConstruction() {
        assertThrows(IllegalArgumentException.class,
                () -> at(Instant.parse("2026-12-02T04:00:00Z"),true,true,0));
        assertThrows(IllegalArgumentException.class,
                () -> at(Instant.parse("2026-12-02T04:00:00Z"),true,true,10081));
    }
}
