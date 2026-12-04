package com.example.remoteops.alert;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AlertEventRepository extends JpaRepository<AlertEvent, Long> {

    List<AlertEvent> findByRuleIdAndHostIdAndStatusIn(Long ruleId, Long hostId, Collection<String> statuses);

    List<AlertEvent> findByRuleIdAndStatusIn(Long ruleId, Collection<String> statuses);

    List<AlertEvent> findByHostIdAndStatusIn(Long hostId, Collection<String> statuses);

    Optional<AlertEvent> findFirstByRuleIdAndHostIdOrderByTriggeredAtDesc(Long ruleId, Long hostId);

    List<AlertEvent> findTop5ByStatusInOrderByTriggeredAtDesc(Collection<String> statuses);

    long countByStatusIn(Collection<String> statuses);

    @Query("select e from AlertEvent e where " +
            "(:status is null or e.status = :status) and " +
            "(:level is null or e.level = :level) and " +
            "(:keyword is null or lower(e.hostName) like lower(concat('%', :keyword, '%')) " +
            "or lower(e.ruleName) like lower(concat('%', :keyword, '%')) " +
            "or lower(e.message) like lower(concat('%', :keyword, '%')))")
    Page<AlertEvent> search(@Param("status") String status,
                            @Param("level") String level,
                            @Param("keyword") String keyword,
                            Pageable pageable);

    @Query("select e.level as level, count(e) as total from AlertEvent e " +
            "where e.status in :statuses group by e.level")
    List<LevelCount> countGroupByLevel(@Param("statuses") Collection<String> statuses);

    interface LevelCount {
        String getLevel();

        long getTotal();
    }
}
