package com.projexa.coaching.tenancy.controller;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PlatformInstituteSetupControllerTest {
    @Test void profileAndProgressWritesAreTransactionalAndPlatformManageProtected() throws Exception {
        var profile = PlatformInstituteSetupController.class.getMethod("updateProfile", UUID.class, Map.class, Authentication.class);
        var progress = PlatformInstituteSetupController.class.getMethod("progress", UUID.class, Map.class, Authentication.class);
        assertNotNull(profile.getAnnotation(Transactional.class));
        assertNotNull(progress.getAnnotation(Transactional.class));
        assertTrue(profile.getAnnotation(PreAuthorize.class).value().contains("platform.institutes.manage"));
        assertTrue(progress.getAnnotation(PreAuthorize.class).value().contains("platform.institutes.manage"));
    }
}
