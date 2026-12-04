package com.example.remoteops.task;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 可复用的批量任务模板：保存模块、参数与目标主机，一次点击即可再次下发。 */
@Entity
@Table(name = "task_template")
@Getter
@Setter
public class TaskTemplate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 128)
    private String name;

    @Column(name = "module_code", nullable = false, length = 64)
    private String moduleCode;

    @Column(name = "module_name", length = 128)
    private String moduleName;

    @Column(name = "params_json", columnDefinition = "TEXT")
    private String paramsJson;

    /** 逗号分隔的主机 ID，保持选择顺序。 */
    @Column(name = "host_ids", nullable = false, length = 1024)
    private String hostIds;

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
