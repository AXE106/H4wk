package com.example.remoteops.task;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 一次模块执行的持久化记录。结果以 JSON 文本保存，历史不随主机删除而消失。 */
@Entity
@Table(name = "task_execution")
@Getter
@Setter
public class TaskExecution {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "task_uuid", nullable = false, unique = true, length = 64)
    private String taskUuid;

    @Column(name = "batch_id", length = 64)
    private String batchId;

    @Column(name = "module_code", nullable = false, length = 64)
    private String moduleCode;

    @Column(name = "module_name", length = 128)
    private String moduleName;

    @Column(name = "host_id", nullable = false)
    private Long hostId;

    @Column(name = "host_name", length = 128)
    private String hostName;

    @Column(name = "credential_id")
    private Long credentialId;

    @Column(name = "params_json", columnDefinition = "TEXT")
    private String paramsJson;

    @Column(name = "status", nullable = false, length = 24)
    private String status;

    @Column(name = "result_json", columnDefinition = "LONGTEXT")
    private String resultJson;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "operator", nullable = false, length = 64)
    private String operator;

    @Column(name = "client_ip", length = 64)
    private String clientIp;

    @Column(name = "started_at")
    private LocalDateTime startedAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @Column(name = "duration_ms")
    private Long durationMs;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
