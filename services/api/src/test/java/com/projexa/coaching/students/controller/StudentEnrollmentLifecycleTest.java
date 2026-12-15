package com.projexa.coaching.students.controller;

import com.projexa.coaching.common.exceptions.ApiException;
import com.projexa.coaching.common.tenant.TenantContextHolder;
import com.projexa.coaching.students.service.StudentService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class StudentEnrollmentLifecycleTest {
    private static final UUID TENANT = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID STUDENT = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID YEAR = UUID.fromString("20000000-0000-0000-0000-000000000001");
    private static final UUID CLASS_ID = UUID.fromString("30000000-0000-0000-0000-000000000001");
    private static final UUID STREAM = UUID.fromString("40000000-0000-0000-0000-000000000001");
    private static final UUID BATCH = UUID.fromString("50000000-0000-0000-0000-000000000001");
    private static final UUID PROGRAM = UUID.fromString("60000000-0000-0000-0000-000000000001");

    private JdbcTemplate db;
    private StudentController controller;

    @BeforeEach
    void setUp() {
        TenantContextHolder.set(TENANT);
        db = mock(JdbcTemplate.class);
        controller = new StudentController(mock(StudentService.class), db);
        when(db.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    void rejectsInactiveStudentBeforeEnrollmentWrites() {
        stubStatus("students", "INACTIVE");
        stubStatus("academic_years", "ACTIVE");
        stubFlag("classes", true);

        ApiException error = assertThrows(ApiException.class, () -> controller.enroll(STUDENT, request(null, null)));
        assertEquals("Student is not active", error.getMessage());
        verify(db, never()).queryForMap(anyString(), any(Object[].class));
        verify(db, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void rejectsArchivedAcademicYear() {
        stubStatus("students", "ACTIVE");
        stubStatus("academic_years", "ARCHIVED");
        stubFlag("classes", true);

        ApiException error = assertThrows(ApiException.class, () -> controller.enroll(STUDENT, request(null, null)));
        assertEquals("Academic year is not active", error.getMessage());
        verify(db, never()).queryForMap(anyString(), any(Object[].class));
        verify(db, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void rejectsInactiveClass() {
        stubStatus("students", "ACTIVE");
        stubStatus("academic_years", "ACTIVE");
        stubFlag("classes", false);

        ApiException error = assertThrows(ApiException.class, () -> controller.enroll(STUDENT, request(null, null)));
        assertEquals("Class is not active", error.getMessage());
        verify(db, never()).queryForMap(anyString(), any(Object[].class));
        verify(db, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void rejectsInactiveStream() {
        stubStatus("students", "ACTIVE");
        stubStatus("academic_years", "ACTIVE");
        stubFlag("classes", true);
        stubFlag("streams", false);

        ApiException error = assertThrows(ApiException.class, () -> controller.enroll(STUDENT, request(STREAM, null)));
        assertEquals("Stream is not active", error.getMessage());
        verify(db, never()).queryForMap(anyString(), any(Object[].class));
        verify(db, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void rejectsInactiveProgramBoundToBatch() {
        stubStatus("students", "ACTIVE");
        stubStatus("academic_years", "ACTIVE");
        stubFlag("classes", true);
        stubFlag("programs", false);
        Map<String, Object> batch = new HashMap<>();
        batch.put("class_id", CLASS_ID);
        batch.put("stream_id", null);
        batch.put("academic_year_id", YEAR);
        batch.put("program_id", PROGRAM);
        batch.put("capacity", 20);
        batch.put("status", "ACTIVE");
        when(db.queryForMap(anyString(), any(Object[].class))).thenReturn(batch);

        ApiException error = assertThrows(ApiException.class, () -> controller.enroll(STUDENT, request(null, PROGRAM)));
        assertEquals("Program is not active", error.getMessage());
        verify(db, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void rejectsEnrollmentWhenBatchCapacityIsReached() {
        stubStatus("students", "ACTIVE");
        stubStatus("academic_years", "ACTIVE");
        stubFlag("classes", true);
        Map<String, Object> batch = new HashMap<>();
        batch.put("class_id", CLASS_ID);
        batch.put("stream_id", null);
        batch.put("academic_year_id", YEAR);
        batch.put("program_id", null);
        batch.put("capacity", 1);
        batch.put("status", "ACTIVE");
        when(db.queryForMap(anyString(), any(Object[].class))).thenReturn(batch);

        ApiException error = assertThrows(ApiException.class, () -> controller.enroll(STUDENT, request(null, null)));

        assertEquals("BATCH_CAPACITY_REACHED", error.getCode());
        verify(db, never()).update(anyString(), any(Object[].class));
    }

    private StudentController.EnrollmentRequest request(UUID streamId, UUID programId) {
        return new StudentController.EnrollmentRequest(YEAR, CLASS_ID, streamId, BATCH, programId);
    }

    private void stubStatus(String table, String status) {
        String sql = "select status from " + table + " where id=? and tenant_id=? for share";
        when(db.queryForObject(eq(sql), eq(String.class), any(Object[].class))).thenReturn(status);
    }

    private void stubFlag(String table, boolean active) {
        String sql = "select active from " + table + " where id=? and tenant_id=? for share";
        when(db.queryForObject(eq(sql), eq(Boolean.class), any(Object[].class))).thenReturn(active);
    }
}
