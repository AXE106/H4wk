package com.example.remoteops.alert;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AlertRuleRepository extends JpaRepository<AlertRule, Long> {

    boolean existsByName(String name);

    Optional<AlertRule> findByName(String name);

    List<AlertRule> findByEnabledTrueOrderByIdAsc();

    long countByEnabledTrue();

    @Query("select distinct r.hostId from AlertRule r where r.enabled = true and r.hostId is not null order by r.hostId")
    List<Long> findEnabledHostIds();

    @Query("select count(r) from AlertRule r where r.enabled = true and r.hostId is null")
    long countEnabledGlobalRules();

    List<AlertRule> findAllByOrderByIdAsc();
}
