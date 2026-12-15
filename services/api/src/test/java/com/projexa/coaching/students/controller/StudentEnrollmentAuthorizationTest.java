package com.projexa.coaching.students.controller;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class StudentEnrollmentAuthorizationTest {
    @Test
    void enrollmentEndpointAllowsStudentsManagePermission() throws NoSuchMethodException {
        PreAuthorize policy = StudentController.class
                .getMethod("enroll", UUID.class, StudentController.EnrollmentRequest.class)
                .getAnnotation(PreAuthorize.class);

        assertNotNull(policy);
        assertTrue(policy.value().contains("hasAuthority('students.manage')"),
                "The students.manage permission must authorize enrollment");
        assertTrue(policy.value().contains("hasAuthority('students.update')"),
                "The existing students.update permission must remain supported");
        assertTrue(policy.value().contains("hasAuthority('settings.manage')"),
                "The settings.manage permission must remain supported");
    }
}
