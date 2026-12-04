package com.example.remoteops.host;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface HostRepository extends JpaRepository<ManagedHost, Long> {

    Optional<ManagedHost> findByName(String name);

    boolean existsByName(String name);

    @Query("""
            SELECT h FROM ManagedHost h
            WHERE (:keyword IS NULL OR :keyword = '' OR
                   LOWER(h.name) LIKE LOWER(CONCAT('%', :keyword, '%')) OR
                   LOWER(h.hostname) LIKE LOWER(CONCAT('%', :keyword, '%')))
              AND (:groupId IS NULL OR h.group.id = :groupId)
              AND (:status IS NULL OR :status = '' OR h.status = :status)
            """)
    Page<ManagedHost> search(@Param("keyword") String keyword,
                             @Param("groupId") Long groupId,
                             @Param("status") String status,
                             Pageable pageable);

    long countByStatus(String status);

    long countByGroupId(Long groupId);

    @Query("select h.group.id as groupId, count(h) as total from ManagedHost h " +
            "where h.group is not null group by h.group.id")
    List<GroupCount> countGrouped();

    interface GroupCount {
        Long getGroupId();

        long getTotal();
    }
}
