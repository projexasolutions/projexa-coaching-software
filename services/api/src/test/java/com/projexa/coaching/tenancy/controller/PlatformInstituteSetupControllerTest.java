package com.projexa.coaching.tenancy.controller;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PlatformInstituteSetupControllerTest {
    @Test void profileAndProgressWritesAreTransactionalAndPlatformManageProtected() throws Exception {
        var profile = PlatformInstituteSetupController.class.getMethod("updateProfile", UUID.class, Map.class, Authentication.class);
        var progress = PlatformInstituteSetupController.class.getMethod("progress", UUID.class, Map.class, Authentication.class);
        assertNotNull(profile.getAnnotation(Transactional.class));
        assertNotNull(progress.getAnnotation(Transactional.class));
        assertTrue(profile.getAnnotation(PreAuthorize.class).value().contains("platform.institutes.manage"));
        assertTrue(progress.getAnnotation(PreAuthorize.class).value().contains("platform.institutes.manage"));
    }
    @Test void overviewIsReadOnlyAndDoesNotCreateSetupProfileAsGetSideEffect() {
        JdbcTemplate db = mock(JdbcTemplate.class);
        Authentication auth = mock(Authentication.class);
        UUID tenantId = UUID.fromString("00000000-0000-0000-0000-000000000123");
        when(auth.getName()).thenReturn("00000000-0000-0000-0000-000000000099");
        when(db.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1);
        when(db.queryForMap(anyString(), any(Object[].class))).thenReturn(Map.of(
            "tenant_id", tenantId,
            "institute_name", "Test Institute"
        ));

        PlatformInstituteSetupController controller = new PlatformInstituteSetupController(db);
        controller.overview(tenantId, auth);

        verify(db, never()).update(anyString(), any(Object[].class));
        verify(db).queryForMap(contains("left join institute_setup_profiles"), any(Object[].class));
    }

}
