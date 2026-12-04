package com.example.remoteops.monitor.dto;

import java.util.Map;

/** 第三阶段监控相关 DTO。 */
public final class MonitorDtos {

    private MonitorDtos() {}

    public record HostInfo(
            String hostname,
            String osName,
            String osVersion,
            String kernel,
            String architecture,
            String cpuModel,
            int cpuCores,
            long totalMemoryBytes,
            String uptime,
            String collectedAt
    ) {}

    public record MetricSnapshot(
            Long hostId,
            String hostName,
            double cpuUsage,
            long memTotal,
            long memUsed,
            double memUsage,
            long diskTotal,
            long diskUsed,
            double diskUsage,
            String loadAverage,
            long netRxBytes,
            long netTxBytes,
            String collectedAt,
            Map<String, DiskUsage> disks
    ) {}

    public record DiskUsage(String mount, long total, long used, double usage) {}

    public record MetricHistory(java.util.List<MetricPoint> points) {}

    public record MetricPoint(
            String time,
            Double cpuUsage,
            Double memUsage,
            Double diskUsage,
            Long netRxBytes,
            Long netTxBytes
    ) {}
}
