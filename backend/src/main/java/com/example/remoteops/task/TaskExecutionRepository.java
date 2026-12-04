package com.example.remoteops.task;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface TaskExecutionRepository extends JpaRepository<TaskExecution, Long> {

    Optional<TaskExecution> findByTaskUuid(String taskUuid);

    List<TaskExecution> findByBatchIdOrderByIdAsc(String batchId);

    long countByStatus(String status);

    @Query("select t.status as status, count(t) as total from TaskExecution t " +
            "where t.createdAt >= :from group by t.status")
    List<StatusCount> countGroupByStatus(@Param("from") LocalDateTime from);

    @Query("select t from TaskExecution t where " +
            "(:status is null or t.status = :status) and " +
            "(:moduleCode is null or t.moduleCode = :moduleCode) and " +
            "(:keyword is null or lower(t.hostName) like lower(concat('%', :keyword, '%')) " +
            "or lower(t.moduleName) like lower(concat('%', :keyword, '%')) " +
            "or lower(t.operator) like lower(concat('%', :keyword, '%')) " +
            "or lower(t.taskUuid) like lower(concat('%', :keyword, '%')))")
    Page<TaskExecution> search(@Param("status") String status,
                               @Param("moduleCode") String moduleCode,
                               @Param("keyword") String keyword,
                               Pageable pageable);

    interface StatusCount {
        String getStatus();

        long getTotal();
    }
}
