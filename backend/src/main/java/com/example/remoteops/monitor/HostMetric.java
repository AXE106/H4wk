package com.example.remoteops.monitor;

import com.example.remoteops.host.ManagedHost;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/** 主机资源指标历史记录。 */
@Entity
@Table(name = "host_metric_record")
public class HostMetric {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "host_id", nullable = false)
    private ManagedHost host;

    @Column(name = "cpu_usage")
    private Double cpuUsage;

    @Column(name = "mem_total")
    private Long memTotal;

    @Column(name = "mem_used")
    private Long memUsed;

    @Column(name = "mem_usage")
    private Double memUsage;

    @Column(name = "disk_total")
    private Long diskTotal;

    @Column(name = "disk_used")
    private Long diskUsed;

    @Column(name = "disk_usage")
    private Double diskUsage;

    @Column(name = "load_avg", length = 64)
    private String loadAverage;

    @Column(name = "net_rx_bytes")
    private Long netRxBytes;

    @Column(name = "net_tx_bytes")
    private Long netTxBytes;

    @Column(name = "collected_at", nullable = false, updatable = false)
    private LocalDateTime collectedAt = LocalDateTime.now();

    public Long getId() { return id; }
    public ManagedHost getHost() { return host; }
    public void setHost(ManagedHost host) { this.host = host; }
    public Double getCpuUsage() { return cpuUsage; }
    public void setCpuUsage(Double cpuUsage) { this.cpuUsage = cpuUsage; }
    public Long getMemTotal() { return memTotal; }
    public void setMemTotal(Long memTotal) { this.memTotal = memTotal; }
    public Long getMemUsed() { return memUsed; }
    public void setMemUsed(Long memUsed) { this.memUsed = memUsed; }
    public Double getMemUsage() { return memUsage; }
    public void setMemUsage(Double memUsage) { this.memUsage = memUsage; }
    public Long getDiskTotal() { return diskTotal; }
    public void setDiskTotal(Long diskTotal) { this.diskTotal = diskTotal; }
    public Long getDiskUsed() { return diskUsed; }
    public void setDiskUsed(Long diskUsed) { this.diskUsed = diskUsed; }
    public Double getDiskUsage() { return diskUsage; }
    public void setDiskUsage(Double diskUsage) { this.diskUsage = diskUsage; }
    public String getLoadAverage() { return loadAverage; }
    public void setLoadAverage(String loadAverage) { this.loadAverage = loadAverage; }
    public Long getNetRxBytes() { return netRxBytes; }
    public void setNetRxBytes(Long netRxBytes) { this.netRxBytes = netRxBytes; }
    public Long getNetTxBytes() { return netTxBytes; }
    public void setNetTxBytes(Long netTxBytes) { this.netTxBytes = netTxBytes; }
    public LocalDateTime getCollectedAt() { return collectedAt; }
}
