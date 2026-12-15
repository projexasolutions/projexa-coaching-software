package com.projexa.coaching.academics.service;

import com.projexa.coaching.academics.entity.Stream;
import com.projexa.coaching.academics.repository.StreamRepository;
import com.projexa.coaching.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class StreamServiceTest {
    private static final UUID TENANT = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID STREAM = UUID.fromString("20000000-0000-0000-0000-000000000002");

    private StreamRepository repository;
    private StreamService service;

    @BeforeEach
    void setUp() {
        TenantContextHolder.set(TENANT);
        repository = mock(StreamRepository.class);
        service = new StreamService(repository);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    void updateLocksTenantScopedStreamBeforeChangingLifecycleFields() {
        Stream current = new Stream();
        current.setTenantId(TENANT);
        current.setName("Science");
        current.setActive(true);
        when(repository.findByIdAndTenantIdForUpdate(STREAM, TENANT)).thenReturn(Optional.of(current));
        when(repository.save(any(Stream.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Stream replacement = new Stream();
        replacement.setName("Science Updated");
        replacement.setActive(false);

        Stream saved = service.update(STREAM, replacement);

        assertSame(current, saved);
        assertFalse(saved.isActive());
        verify(repository).findByIdAndTenantIdForUpdate(STREAM, TENANT);
        verify(repository, never()).findByIdAndTenantId(STREAM, TENANT);
    }

    @Test
    void deleteLocksTenantScopedStreamBeforeDeactivation() {
        Stream current = new Stream();
        current.setTenantId(TENANT);
        current.setName("Commerce");
        current.setActive(true);
        when(repository.findByIdAndTenantIdForUpdate(STREAM, TENANT)).thenReturn(Optional.of(current));
        when(repository.save(any(Stream.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.delete(STREAM);

        assertFalse(current.isActive());
        verify(repository).findByIdAndTenantIdForUpdate(STREAM, TENANT);
        verify(repository, never()).findByIdAndTenantId(STREAM, TENANT);
    }
}
