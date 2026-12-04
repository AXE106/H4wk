package com.example.remoteops.monitor;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface HostMetricRepository extends JpaRepository<HostMetric, Long> {

    /** 查询某主机最近 N 条指标（按 id 倒序）。 */
    List<HostMetric> findTopNByHostIdOrderByIdDesc(Long hostId, int limit);
}
