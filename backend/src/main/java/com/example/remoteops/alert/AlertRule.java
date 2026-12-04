package com.example.remoteops.alert;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 告警规则：按指标阈值对指定主机（或全部主机）进行评估。 */
@Entity
@Table(name = "alert_rule")
@Getter
@Setter
public class AlertRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 128)
    private String name;

    /** NULL 表示对全部主机生效。 */
    @Column(name = "host_id")
    private Long hostId;

    @Column(nullable = false, length = 16)
    private String metric;

    @Column(nullable = false, length = 8)
    private String comparator;

    @Column(nullable = false)
    private Double threshold;

    @Column(nullable = false, length = 16)
    private String level;

    @Column(nullable = false)
    private Boolean enabled = true;

    @Column(name = "silence_minutes", nullable = false)
    private Integer silenceMinutes = 30;

    @Column(length = 255)
    private String description;

    @Column(name = "created_by", length = 64)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
