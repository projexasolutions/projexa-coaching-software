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
 
    @Test void overviewDoesNotCreateSetupProfileAsReadSideEffect() {
        when(db.queryForMap(anyString(), any(Object[].class))).thenReturn(Map.of(
                "institute_name", "Test Institute",
                "slug", "test-institute",
                "institute_type", "OTHER"));
        when(db.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1);

        controller.overview();

        verify(db, never()).update(anyString(), any(Object[].class));
        verify(db).queryForMap(contains("left join institute_setup_profiles"), any(Object[].class));
    }

    @Test void goLiveRequiresPersistedReadyForReviewState() {
        when(db.queryForObject(contains("for update"), eq(String.class), any(Object[].class))).thenReturn("CONFIGURING");

        assertThrows(ApiException.class, () -> controller.progress(Map.of("status", "GO_LIVE")));

        verify(db).queryForObject(contains("for update"), eq(String.class), any(Object[].class));
        verify(db, never()).queryForMap(anyString(), any(Object[].class));
        verify(db, never()).update(contains("set current_step=coalesce"), any(Object[].class));
    }

    @Test void goLiveFromReadyForReviewRetainsReadinessChecksAndSetsTimestampOnce() {
        when(db.queryForObject(contains("for update"), eq(String.class), any(Object[].class))).thenReturn("READY_FOR_REVIEW");
        when(db.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1);
        when(db.queryForMap(contains("select tn.name institute_name"), any(Object[].class))).thenReturn(Map.of(
                "institute_name", "Test Institute", "slug", "test-institute", "institute_type", "OTHER"));

        controller.progress(Map.of("status", "GO_LIVE"));

        verify(db).update(contains("go_live_at=coalesce(go_live_at,current_timestamp)"), any(Object[].class));
        verify(db).update(contains("set current_step=coalesce"), any(Object[].class));
    }

    @Test void alreadyLiveGoLiveRetryIsIdempotentAndDoesNotRewriteTimestamp() {
        when(db.queryForObject(contains("for update"), eq(String.class), any(Object[].class))).thenReturn("GO_LIVE");

        assertDoesNotThrow(() -> controller.progress(Map.of("status", "GO_LIVE")));

        verify(db, never()).queryForMap(anyString(), any(Object[].class));
        verify(db, never()).update(contains("go_live_at"), any(Object[].class));
        verify(db, never()).update(contains("set current_step=coalesce"), any(Object[].class));
    }

    @Test void liveSetupCannotBeDowngradedThroughProgressEndpoint() {
        when(db.queryForObject(contains("for update"), eq(String.class), any(Object[].class))).thenReturn("GO_LIVE");

        assertThrows(ApiException.class, () -> controller.progress(Map.of("status", "CONFIGURING")));

        verify(db, never()).update(contains("set current_step=coalesce"), any(Object[].class));
    }

}
