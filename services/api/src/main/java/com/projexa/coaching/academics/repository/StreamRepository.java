package com.projexa.coaching.academics.repository;

import com.projexa.coaching.academics.entity.Stream;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StreamRepository extends JpaRepository<Stream, UUID> {
    List<Stream> findAllByTenantId(UUID tenantId);
    Optional<Stream> findByIdAndTenantId(UUID id, UUID tenantId);

    /** Serializes stream lifecycle changes with attendance session creation. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Stream s where s.id = :id and s.tenantId = :tenantId")
    Optional<Stream> findByIdAndTenantIdForUpdate(@Param("id") UUID id, @Param("tenantId") UUID tenantId);
}