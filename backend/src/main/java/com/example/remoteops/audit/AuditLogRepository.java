package com.example.remoteops.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    @Query("""
            SELECT a FROM AuditLog a
            WHERE (:username IS NULL OR :username = '' OR a.username LIKE CONCAT('%', :username, '%'))
              AND (:operation IS NULL OR :operation = '' OR a.operation LIKE CONCAT('%', :operation, '%'))
            """)
    Page<AuditLog> search(@Param("username") String username,
                          @Param("operation") String operation,
                          Pageable pageable);

    @Query("SELECT COUNT(a) FROM AuditLog a WHERE a.createdAt >= :from")
    long countSince(@Param("from") LocalDateTime from);
}
