package com.projexa.coaching.tenancy.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.projexa.coaching.common.exceptions.ApiException;
import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InstituteSetupControllerTest {
    private static final UUID TENANT = UUID.fromString("00000000-0000-0000-0000-000000000321");
    private JdbcTemplate db;
    private InstituteSetupController controller;

    @BeforeEach void setUp() {
        TenantContextHolder.set(TENANT);
        db = mock(JdbcTemplate.class);
        controller = new InstituteSetupController(db, new ObjectMapper());
    }

    @AfterEach void clearTenant() { TenantContextHolder.clear(); }

    @Test void invalidStepIsRejectedBeforeCreatingSetupProfile() {
        assertThrows(ApiException.class, () -> controller.progress(Map.of("currentStep", "INVALID")));
        verifyNoInteractions(db);
    }

    @Test void completedStepsRejectUnknownNamesBeforeCreatingSetupProfile() {
        assertThrows(ApiException.class, () -> controller.progress(Map.of(
                "completedSteps", "[\"INSTITUTE_PROFILE\",\"UNKNOWN\"]")));
        verifyNoInteractions(db);
    }

    @Test void completedStepsRejectDuplicatesBeforeCreatingSetupProfile() {
        assertThrows(ApiException.class, () -> controller.progress(Map.of(
                "completedSteps", "[\"INSTITUTE_PROFILE\",\"INSTITUTE_PROFILE\"]")));
        verifyNoInteractions(db);
    }

    @Test void invalidProfileDoesNotCreateSetupProfile() {
        assertThrows(ApiException.class, () -> controller.updateProfile(Map.of("instituteName", "", "slug", "valid-slug")));
        verifyNoInteractions(db);
    }

    @Test void setupWritesAreTransactionalAndPermissionProtected() throws Exception {
        var overview = InstituteSetupController.class.getMethod("overview");
        var profile = InstituteSetupController.class.getMethod("updateProfile", Map.class);
        var progress = InstituteSetupController.class.getMethod("progress", Map.class);
        assertTrue(overview.getAnnotation(PreAuthorize.class).value().contains("setup.manage"));
        assertNotNull(profile.getAnnotation(Transactional.class));
        assertNotNull(progress.getAnnotation(Transactional.class));
        assertTrue(profile.getAnnotation(PreAuthorize.class).value().contains("setup.manage"));
        assertTrue(progress.getAnnotation(PreAuthorize.class).value().contains("setup.manage"));
    }
}
