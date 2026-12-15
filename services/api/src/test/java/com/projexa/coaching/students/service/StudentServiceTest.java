package com.projexa.coaching.students.service;

import com.projexa.coaching.common.exceptions.ApiException;
import com.projexa.coaching.common.tenant.TenantContextHolder;
import com.projexa.coaching.students.entity.Student;
import com.projexa.coaching.students.repository.StudentRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StudentServiceTest {
    private static final UUID TENANT = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private StudentRepository repo;
    private StudentService service;

    @BeforeEach
    void setUp() {
        TenantContextHolder.set(TENANT);
        repo = mock(StudentRepository.class);
        service = new StudentService(repo);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    void createRejectsAdmissionNumberLongerThanDatabaseColumn() {
        Student student = new Student();
        student.setAdmissionNumber("A".repeat(101));
        student.setFirstName("Jane");

        ApiException error = assertThrows(ApiException.class, () -> service.create(student));

        assertEquals("VALIDATION_ERROR", error.getCode());
        verify(repo, never()).saveAndFlush(any());
    }

    @Test
    void createRejectsPhoneLongerThanDatabaseColumn() {
        Student student = new Student();
        student.setAdmissionNumber("A1");
        student.setFirstName("Jane");
        student.setPhone("1".repeat(31));

        ApiException error = assertThrows(ApiException.class, () -> service.create(student));

        assertEquals("VALIDATION_ERROR", error.getCode());
        verify(repo, never()).saveAndFlush(any());
    }

    @Test
    void concurrentAdmissionNumberConstraintIsReturnedAsConflictError() {
        Student student = new Student();
        student.setAdmissionNumber("A1");
        student.setFirstName("Jane");
        when(repo.existsByTenantIdAndAdmissionNumber(TENANT, "A1")).thenReturn(false);
        when(repo.saveAndFlush(student)).thenThrow(new DataIntegrityViolationException("duplicate"));

        ApiException error = assertThrows(ApiException.class, () -> service.create(student));

        assertEquals("DUPLICATE_ADMISSION_NUMBER", error.getCode());
    }
}
