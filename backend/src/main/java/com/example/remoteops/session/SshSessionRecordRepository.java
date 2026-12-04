package com.example.remoteops.session;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SshSessionRecordRepository extends JpaRepository<SshSessionRecord, Long> {

    Optional<SshSessionRecord> findBySessionUuid(String sessionUuid);

    List<SshSessionRecord> findAllBySessionUuidIn(Collection<String> sessionUuids);

    @Query("""
            SELECT s FROM SshSessionRecord s
            WHERE (:status IS NULL OR :status = '' OR s.status = :status)
            """)
    Page<SshSessionRecord> search(@Param("status") String status, Pageable pageable);

    long countByStatus(String status);
}
