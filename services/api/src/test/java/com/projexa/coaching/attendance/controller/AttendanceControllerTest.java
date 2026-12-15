package com.projexa.coaching.attendance.controller;

import com.projexa.coaching.common.security.ResourceAccess;
import com.projexa.coaching.common.events.DomainEvent;
import com.projexa.coaching.common.events.DomainEventPublisher;
import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.security.core.Authentication;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AttendanceControllerTest {
    private static final UUID TENANT = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID SESSION = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID BATCH = UUID.fromString("20000000-0000-0000-0000-000000000001");
    private static final UUID STUDENT = UUID.fromString("30000000-0000-0000-0000-000000000001");
    private static final UUID SUBJECT = UUID.fromString("40000000-0000-0000-0000-000000000001");
    private static final UUID TEACHER = UUID.fromString("50000000-0000-0000-0000-000000000001");
    private static final String ACTIVE_ENROLLMENT_SQL = "select count(*) from enrollments e join students s on s.id=e.student_id and s.tenant_id=e.tenant_id and s.status='ACTIVE' where e.tenant_id=? and e.student_id=? and e.batch_id=? and e.status='ACTIVE'";

    private JdbcTemplate db;
    private ResourceAccess access;
    private DomainEventPublisher eventPublisher;
    private AttendanceController controller;

    @BeforeEach
    void setUp() {
        TenantContextHolder.set(TENANT);
        db = mock(JdbcTemplate.class);
        access = mock(ResourceAccess.class);
        eventPublisher = mock(DomainEventPublisher.class);
        controller = new AttendanceController(db, access, eventPublisher);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    void bulkNormalizesStatusAndUsesTenantGuardedUpsert() {
        when(db.queryForObject(eq("select batch_id from attendance_sessions where id=? and tenant_id=?"), eq(UUID.class), eq(SESSION), eq(TENANT))).thenReturn(BATCH);
        when(db.queryForObject(eq("select status from attendance_sessions where id=? and tenant_id=? for update"), eq(String.class), eq(SESSION), eq(TENANT))).thenReturn("OPEN");
        when(db.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1);
        when(db.update(anyString(), any(Object[].class))).thenReturn(1);

        controller.bulk(SESSION, new AttendanceController.BulkRequest(List.of(new AttendanceController.RecordItem(STUDENT, " present "))));
        
        var sql = org.mockito.ArgumentCaptor.forClass(String.class);
        var args = org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(db).update(sql.capture(), args.capture());
        assertTrue(sql.getValue().contains("where attendance_records.tenant_id=excluded.tenant_id"));
        assertEquals("PRESENT", args.getValue()[4]);
        verify(db).queryForObject(eq("select status from attendance_sessions where id=? and tenant_id=? for update"), eq(String.class), eq(SESSION), eq(TENANT));
    }

    @Test
    void checkInIncludesSessionIdAndUsesTenantGuardedUpsert() {
        when(db.queryForObject(eq("select batch_id from attendance_sessions where id=? and tenant_id=?"), eq(UUID.class), eq(SESSION), eq(TENANT))).thenReturn(BATCH);
        when(db.queryForObject(eq("select status from attendance_sessions where id=? and tenant_id=? for update"), eq(String.class), eq(SESSION), eq(TENANT))).thenReturn("OPEN");
        when(access.requireOwnStudent(eq(TENANT), eq(STUDENT), any(Authentication.class))).thenReturn(STUDENT);
        when(db.queryForObject(eq("select count(*) from enrollments e join students s on s.id=e.student_id and s.tenant_id=e.tenant_id and s.status='ACTIVE' where e.tenant_id=? and e.student_id=? and e.batch_id=? and e.status='ACTIVE'"), eq(Integer.class), eq(TENANT), eq(STUDENT), eq(BATCH))).thenReturn(1);
        when(db.query(eq("select coalesce((settings->'feeAttendanceRestriction'->>'enabled')::boolean,false) from tenant_settings where tenant_id=?"), any(ResultSetExtractor.class), eq(TENANT))).thenReturn(false);
        when(db.queryForObject(eq("select count(*) from student_attendance_restrictions where tenant_id=? and student_id=? and active=true"), eq(Integer.class), eq(TENANT), eq(STUDENT))).thenReturn(0);
        when(db.queryForObject(eq("select count(*) from invoices where tenant_id=? and student_id=? and status in ('UNPAID','PARTIALLY_PAID') and due_date<current_date"), eq(Integer.class), eq(TENANT), eq(STUDENT))).thenReturn(0);
        when(db.update(anyString(), any(Object[].class))).thenReturn(1);
        Authentication auth = new UsernamePasswordAuthenticationToken(STUDENT, null, List.of(new SimpleGrantedAuthority("ROLE_STUDENT")));

        Map<String,Object> result = controller.checkIn(SESSION, new AttendanceController.CheckIn(STUDENT), auth);

        assertEquals(true, result.get("allowed"));
        var sql = org.mockito.ArgumentCaptor.forClass(String.class);
        var args = org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(db).update(sql.capture(), args.capture());
        assertTrue(sql.getValue().contains("where attendance_records.tenant_id=excluded.tenant_id"));
        assertEquals(SESSION, args.getValue()[2]);
        assertEquals(STUDENT, args.getValue()[3]);
        assertEquals("PRESENT", args.getValue()[4]);
        assertTrue(sql.getValue().contains("attendance_records.status in ('UNMARKED','PRESENT')"));
    }

    @Test
    void sessionSummaryExcludesInactiveStudents() {
        when(db.queryForObject(eq("select batch_id from attendance_sessions where id=? and tenant_id=?"), eq(UUID.class), eq(SESSION), eq(TENANT))).thenReturn(BATCH);
        when(db.queryForMap(anyString(), any(Object[].class))).thenReturn(Map.of("total", 0));

        controller.summary(SESSION);

        var sql = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(db).queryForMap(sql.capture(), any(Object[].class));
        assertTrue(sql.getValue().contains("st.status='ACTIVE'"));
        assertTrue(sql.getValue().contains("e.status='ACTIVE'"));
    }

    @Test
    void batchSummaryUsesActiveStudentSessionOpportunitiesAndReturnsAggregateForEmptyBatch() {
        when(db.queryForObject(eq("select count(*) from batches where id=? and tenant_id=? and status='ACTIVE'"), eq(Integer.class), eq(BATCH), eq(TENANT))).thenReturn(1);
        when(db.queryForMap(anyString(), any(Object[].class))).thenReturn(Map.of("sessions", 0, "students", 0, "total", 0, "marked", 0, "attendance_percentage", 0));

        controller.batchSummary(BATCH, 500);

        var sql = org.mockito.ArgumentCaptor.forClass(String.class);
        var args = org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(db).queryForMap(sql.capture(), args.capture());
        assertFalse(sql.getValue().toLowerCase().contains("group by"));
        assertTrue(sql.getValue().contains("st.status='ACTIVE'"));
        assertTrue(sql.getValue().contains("count(st.id) total"));
        assertTrue(sql.getValue().contains("nullif(count(st.id),0)"));
        assertTrue(sql.getValue().contains("count(ar.id) filter(where ar.status in ('PRESENT','ABSENT','LATE','LEAVE')) marked"));
        assertFalse(sql.getValue().contains("count(ar.id) marked"));
        assertEquals(366, args.getValue()[2]);
    }

    @Test
    void createSessionLocksBatchToSerializeSessionSlotCreation() {
        when(db.query(anyString(), any(ResultSetExtractor.class), eq(BATCH), eq(TENANT))).thenReturn(BATCH);
        when(db.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(0);
        when(db.update(anyString(), any(Object[].class))).thenReturn(1);
        Map<String,Object> saved = new HashMap<>();
        saved.put("id", SESSION); saved.put("batch_id", BATCH); saved.put("subject_id", null);
        saved.put("teacher_id", null); saved.put("session_date", LocalDate.now());
        saved.put("start_time", LocalTime.of(9,0)); saved.put("end_time", LocalTime.of(10,0)); saved.put("status", "OPEN");
        when(db.queryForMap(anyString(), any(Object[].class))).thenReturn(saved);

        controller.createSession(new AttendanceController.SessionRequest(BATCH, null, null, LocalDate.now(), LocalTime.of(9,0), LocalTime.of(10,0)));

        var lockSql = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(db, org.mockito.Mockito.times(3)).query(lockSql.capture(), any(ResultSetExtractor.class), eq(BATCH), eq(TENANT));
        assertTrue(lockSql.getAllValues().get(0).contains("ay.status='ACTIVE'"));
        assertTrue(lockSql.getAllValues().get(0).contains("c.active=true"));
        assertTrue(lockSql.getAllValues().get(0).contains("for update of b, ay, c"));
        assertTrue(lockSql.getAllValues().get(1).contains("select stream_id from batches"));
        assertTrue(lockSql.getAllValues().get(2).contains("from streams"));
        assertTrue(lockSql.getAllValues().get(2).contains("active=true"));
        assertTrue(lockSql.getAllValues().get(2).contains("for update"));

        var duplicateSql = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(db, atLeastOnce()).queryForObject(duplicateSql.capture(), eq(Integer.class), any(Object[].class));
        assertTrue(duplicateSql.getAllValues().stream()
            .anyMatch(sql -> sql.contains("subject_id IS NOT DISTINCT FROM ?")),
            "Duplicate detection must compare nullable subject IDs without a sentinel UUID.");
        assertFalse(duplicateSql.getAllValues().stream()
            .anyMatch(sql -> sql.contains("coalesce(subject_id")),
            "A valid subject UUID must never alias the NULL subject slot.");
    }
    @Test
    void rejectsSubjectNotMappedToBatchClassAndAcademicYear() {
        when(db.query(anyString(), any(ResultSetExtractor.class), eq(BATCH), eq(TENANT))).thenReturn(BATCH);
        when(db.queryForObject(eq("select count(*) from subjects where id=? and tenant_id=? and active=true"), eq(Integer.class), eq(SUBJECT), eq(TENANT))).thenReturn(1);
        when(db.queryForObject(eq("select count(*) from batches b join class_subjects cs on cs.tenant_id=b.tenant_id and cs.academic_year_id=b.academic_year_id and cs.class_id=b.class_id and cs.subject_id=? where b.id=? and b.tenant_id=? and b.status='ACTIVE'"), eq(Integer.class), eq(SUBJECT), eq(BATCH), eq(TENANT))).thenReturn(0);

        assertThrows(IllegalArgumentException.class, () -> controller.createSession(new AttendanceController.SessionRequest(BATCH, SUBJECT, null, LocalDate.now(), LocalTime.of(9,0), LocalTime.of(10,0))));
        verify(db, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void rejectsTeacherNotAssignedToBatch() {
        when(db.query(anyString(), any(ResultSetExtractor.class), eq(BATCH), eq(TENANT))).thenReturn(BATCH);
        when(db.queryForObject(eq("select count(*) from teacher_batch_assignments tba join teachers te on te.id=tba.teacher_id and te.tenant_id=? join batches b on b.id=tba.batch_id and b.tenant_id=? where tba.teacher_id=? and tba.batch_id=? and te.status='ACTIVE' and b.status='ACTIVE'"), eq(Integer.class), eq(TENANT), eq(TENANT), eq(TEACHER), eq(BATCH))).thenReturn(0);

        assertThrows(IllegalArgumentException.class, () -> controller.createSession(new AttendanceController.SessionRequest(BATCH, null, TEACHER, LocalDate.now(), LocalTime.of(9,0), LocalTime.of(10,0))));
        verify(db, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void rejectsBatchWithInactiveAcademicResources() {
        when(db.query(anyString(), any(ResultSetExtractor.class), eq(BATCH), eq(TENANT))).thenReturn(null);
        assertThrows(IllegalArgumentException.class, () -> controller.createSession(new AttendanceController.SessionRequest(BATCH, null, null, LocalDate.now(), LocalTime.of(9,0), LocalTime.of(10,0))));
        verify(db, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void bulkRejectsInactiveStudentEvenWhenEnrollmentRowRemainsActive() {
        when(db.queryForObject(eq("select batch_id from attendance_sessions where id=? and tenant_id=?"), eq(UUID.class), eq(SESSION), eq(TENANT))).thenReturn(BATCH);
        when(db.queryForObject(eq("select status from attendance_sessions where id=? and tenant_id=? for update"), eq(String.class), eq(SESSION), eq(TENANT))).thenReturn("OPEN");
        when(db.queryForObject(eq(ACTIVE_ENROLLMENT_SQL), eq(Integer.class), eq(TENANT), eq(STUDENT), eq(BATCH))).thenReturn(0);
        assertThrows(IllegalArgumentException.class, () -> controller.bulk(SESSION, new AttendanceController.BulkRequest(List.of(new AttendanceController.RecordItem(STUDENT, "PRESENT")))));
        verify(db, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void checkInRejectsInactiveStudent() {
        when(db.queryForObject(eq("select batch_id from attendance_sessions where id=? and tenant_id=?"), eq(UUID.class), eq(SESSION), eq(TENANT))).thenReturn(BATCH);
        when(db.queryForObject(eq("select status from attendance_sessions where id=? and tenant_id=? for update"), eq(String.class), eq(SESSION), eq(TENANT))).thenReturn("OPEN");
        when(access.requireOwnStudent(eq(TENANT), eq(STUDENT), any(Authentication.class))).thenReturn(STUDENT);
        when(db.queryForObject(eq(ACTIVE_ENROLLMENT_SQL), eq(Integer.class), eq(TENANT), eq(STUDENT), eq(BATCH))).thenReturn(0);
        Authentication auth = new UsernamePasswordAuthenticationToken(STUDENT, null, List.of(new SimpleGrantedAuthority("ROLE_STUDENT")));
        assertThrows(IllegalArgumentException.class, () -> controller.checkIn(SESSION, new AttendanceController.CheckIn(STUDENT), auth));
        verify(db, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void attendanceRosterFiltersInactiveStudents() {
        when(db.queryForObject(eq("select batch_id from attendance_sessions where id=? and tenant_id=?"), eq(UUID.class), eq(SESSION), eq(TENANT))).thenReturn(BATCH);
        when(db.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());
        controller.records(SESSION);
        var sql = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(db).queryForList(sql.capture(), any(Object[].class));
        assertTrue(sql.getValue().contains("st.status='ACTIVE'"));
    }

    @Test
    void closePublishesSessionAndPerStudentAbsentLateEvents() {
        when(db.queryForObject(eq("select batch_id from attendance_sessions where id=? and tenant_id=?"), eq(UUID.class), eq(SESSION), eq(TENANT))).thenReturn(BATCH);
        when(db.update(eq("update attendance_sessions set status='CLOSED' where id=? and tenant_id=? and status='OPEN'"), eq(SESSION), eq(TENANT))).thenReturn(1);
        Map<String,Object> sessionData=new HashMap<>();
        sessionData.put("id",SESSION);sessionData.put("batch_id",BATCH);sessionData.put("subject_id",SUBJECT);
        sessionData.put("teacher_id",TEACHER);sessionData.put("session_date",LocalDate.of(2026,11,30));
        sessionData.put("start_time",LocalTime.of(9,0));sessionData.put("end_time",LocalTime.of(10,0));sessionData.put("status","CLOSED");
        Map<String,Object> counts=Map.of("total",2,"present",0,"absent",1,"late",1,"leave",0,"unmarked",0);
        when(db.queryForMap(anyString(),any(Object[].class))).thenReturn(sessionData,counts);
        UUID absentRecord=UUID.randomUUID(),lateRecord=UUID.randomUUID();
        Map<String,Object> absent=new HashMap<>();absent.put("attendance_record_id",absentRecord);absent.put("student_id",STUDENT);absent.put("status","ABSENT");
        Map<String,Object> late=new HashMap<>();late.put("attendance_record_id",lateRecord);late.put("student_id",UUID.randomUUID());late.put("status","LATE");
        when(db.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(absent,late));

        Map<String,Object> result=controller.close(SESSION);
        assertEquals("CLOSED",result.get("status"));
        var events=org.mockito.ArgumentCaptor.forClass(DomainEvent.class);
        verify(eventPublisher,times(3)).publish(events.capture());
        assertEquals("attendance.session.closed",events.getAllValues().get(0).eventType());
        assertEquals("attendance.absent",events.getAllValues().get(1).eventType());
        assertEquals(absentRecord,events.getAllValues().get(1).aggregateId());
        assertEquals("ABSENT",events.getAllValues().get(1).payload() instanceof Map<?,?> p ? p.get("status") : null);
        assertEquals("attendance.late",events.getAllValues().get(2).eventType());
        assertEquals(lateRecord,events.getAllValues().get(2).aggregateId());
    }

    @Test
    void closeDoesNotPublishWhenSessionCannotTransition() {
        when(db.queryForObject(eq("select batch_id from attendance_sessions where id=? and tenant_id=?"), eq(UUID.class), eq(SESSION), eq(TENANT))).thenReturn(BATCH);
        when(db.update(anyString(),any(Object[].class))).thenReturn(0);
        assertThrows(IllegalArgumentException.class,()->controller.close(SESSION));
        verify(eventPublisher,never()).publish(any(DomainEvent.class));
    }

}
