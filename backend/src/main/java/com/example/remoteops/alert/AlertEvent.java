package com.example.remoteops.alert;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 告警事件。规则删除后事件仍保留，因此不建立外键，仅冗余规则名称与主机名称。
 */
@Entity
@Table(name = "alert_event")
@Getter
@Setter
public class AlertEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "rule_id")
    private Long ruleId;

    @Column(name = "rule_name", length = 128)
    private String ruleName;

    @Column(name = "host_id")
    private Long hostId;

    @Column(name = "host_name", length = 128)
    private String hostName;

    @Column(nullable = false, length = 16)
    private String metric;

    @Column(nullable = false, length = 8)
    private String comparator;

    @Column(nullable = false)
    private Double threshold;

    @Column(name = "actual_value")
    private Double actualValue;

    @Column(nullable = false, length = 16)
    private String level;

    @Column(nullable = false, length = 512)
    private String message;

    @Column(nullable = false, length = 16)
    private String status;

    @Column(name = "triggered_at", nullable = false)
    private LocalDateTime triggeredAt;

    @Column(name = "last_seen_at")
    private LocalDateTime lastSeenAt;

    @Column(name = "acknowledged_at")
    private LocalDateTime acknowledgedAt;

    @Column(name = "acknowledged_by", length = 64)
    private String acknowledgedBy;

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;

    @Column(name = "resolved_by", length = 64)
    private String resolvedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        if (this.triggeredAt == null) this.triggeredAt = now;
        this.createdAt = now;
    }
}
