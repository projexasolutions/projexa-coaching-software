package com.projexa.coaching.common.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SettingsControllerTest {
    private static final UUID TENANT = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private JdbcTemplate db;
    private SettingsController controller;

    @BeforeEach void setUp() {
        TenantContextHolder.set(TENANT);
        db = mock(JdbcTemplate.class);
        controller = new SettingsController(db);
    }

    @AfterEach void clearTenant() { TenantContextHolder.clear(); }

    @Test void getReturnsStoredSettingsObjectWithoutWrapper() {
        when(db.queryForObject(anyString(), eq(String.class), any(Object[].class)))
                .thenReturn("{\"feeAttendanceRestriction\":{\"enabled\":false,\"overdueDays\":3},\"ranking\":{\"visibility\":\"STUDENT_PARENT\"}}");
        Map<String,Object> result = controller.get();
        assertTrue(result.containsKey("feeAttendanceRestriction"));
        assertFalse(result.containsKey("settings"));
        Map<?,?> restriction = (Map<?,?>) result.get("feeAttendanceRestriction");
        assertEquals(Boolean.FALSE, restriction.get("enabled"));
        org.mockito.ArgumentCaptor<Object[]> getArgs = org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(db).queryForObject(contains("settings::text"), eq(String.class), getArgs.capture());
        assertEquals(TENANT, getArgs.getValue()[0]);
    }

    @Test void missingSettingsRowReturnsAnEmptyObject() {
        when(db.queryForObject(anyString(), eq(String.class), any(Object[].class)))
                .thenThrow(new EmptyResultDataAccessException(1));
        assertEquals(Map.of(), controller.get());
    }

    @Test void putPersistsAndReturnsTheSameNestedObject() throws Exception {
        Map<String,Object> settings = Map.of(
                "feeAttendanceRestriction", Map.of("enabled", true, "overdueDays", 3, "graceAmount", 250),
                "ranking", Map.of("visibility", "HIDDEN"),
                "branding", Map.of("primaryColor", "#0f766e"));
        when(db.update(anyString(), any(Object[].class))).thenReturn(1);
        assertEquals(settings, controller.put(settings));
        org.mockito.ArgumentCaptor<Object[]> args = org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(db).update(contains("cast(? as jsonb)"), args.capture());
        Map<?,?> persisted = new ObjectMapper().readValue(String.valueOf(args.getValue()[1]), Map.class);
        assertEquals(settings, persisted);
    }

    @Test void nullSettingsPayloadIsRejectedBeforeWrite() {
        assertThrows(ResponseStatusException.class, () -> controller.put(null));
        verify(db, never()).update(anyString(), any(Object[].class));
    }

    @Test void readsRequireSettingsManagementPermission() throws Exception {
        PreAuthorize guard = SettingsController.class.getMethod("get").getAnnotation(PreAuthorize.class);
        assertNotNull(guard);
        assertTrue(guard.value().contains("settings.manage"));
        assertTrue(guard.value().contains("INSTITUTE_OWNER"));
    }

    @Test void writesRequireSettingsManagementPermission() throws Exception {
        PreAuthorize guard = SettingsController.class.getMethod("put", Map.class).getAnnotation(PreAuthorize.class);
        assertNotNull(guard);
        assertTrue(guard.value().contains("settings.manage"));
    }
}
