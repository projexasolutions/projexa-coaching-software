package com.projexa.coaching.students.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.projexa.coaching.common.exceptions.ApiException;
import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class StudentImportControllerTest {
    private static final UUID TENANT = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private JdbcTemplate db;
    private StudentImportController controller;

    @BeforeEach
    void setUp() {
        TenantContextHolder.set(TENANT);
        db = mock(JdbcTemplate.class);
        controller = new StudentImportController(db, new ObjectMapper());
        when(db.queryForObject(anyString(), eq(Integer.class), eq(TENANT), eq("A1"))).thenReturn(0);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    void previewNormalizesStatusToUppercase() {
        MockMultipartFile file = csv("admissionNumber,firstName,status\nA1,Jane,active\n");

        Map<String, Object> result = controller.preview(file, null, null);

        assertEquals(1, result.get("validRows"));
        List<Map<String, String>> preview = (List<Map<String, String>>) result.get("preview");
        assertEquals("ACTIVE", preview.get(0).get("status"));
    }

    @Test
    void previewRejectsFutureDateOfBirth() {
        MockMultipartFile file = csv("admissionNumber,firstName,dateOfBirth\nA1,Jane,2099-01-01\n");

        Map<String, Object> result = controller.preview(file, null, null);

        assertEquals(0, result.get("validRows"));
        assertEquals(1, result.get("failedRows"));
    }

    @Test
    void previewRejectsRowsWithExtraColumnsInsteadOfSilentlyDroppingData() {
        MockMultipartFile file = csv("admissionNumber,firstName\nA1,Jane,unexpected\n");

        Map<String, Object> result = controller.preview(file, null, null);

        assertEquals(0, result.get("validRows"));
        assertEquals(1, result.get("failedRows"));
        List<Map<String, Object>> errors = (List<Map<String, Object>>) result.get("errors");
        assertTrue(((List<String>) errors.get(0).get("errors")).contains("Row has 3 columns; expected 2"));
    }

    @Test
    void previewRejectsPhoneLongerThanDatabaseColumn() {
        MockMultipartFile file = csv("admissionNumber,firstName,phone\nA1,Jane," + "1".repeat(31) + "\n");

        Map<String, Object> result = controller.preview(file, null, null);

        assertEquals(0, result.get("validRows"));
        assertEquals(1, result.get("failedRows"));
    }

    @Test
    void previewRejectsUnterminatedQuotedField() {
        MockMultipartFile file = csv("admissionNumber,firstName\nA1,\"Jane");

        assertThrows(ApiException.class, () -> controller.preview(file, null, null));
    }

    private MockMultipartFile csv(String content) {
        return new MockMultipartFile("file", "students.csv", "text/csv", content.getBytes());
    }
}
