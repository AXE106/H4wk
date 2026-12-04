package com.example.remoteops.task.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** 第五阶段任务中心 DTO。 */
public final class TaskDtos {

    private TaskDtos() {}

    public record BatchSubmitRequest(
            String moduleCode,
            List<Long> hostIds,
            Long credentialId,
            Map<String, String> params
    ) {}

    public record BatchSubmitResponse(
            String batchId,
            List<Long> taskIds,
            int total
    ) {}

    public record TaskView(
            Long id,
            String taskUuid,
            String batchId,
            String moduleCode,
            String moduleName,
            Long hostId,
            String hostName,
            String status,
            String operator,
            String clientIp,
            LocalDateTime startedAt,
            LocalDateTime finishedAt,
            Long durationMs,
            String resultPreview,
            String errorMessage,
            LocalDateTime createdAt
    ) {}

    public record TaskDetail(
            Long id,
            String taskUuid,
            String batchId,
            String moduleCode,
            String moduleName,
            String hostName,
            String status,
            String paramsJson,
            String resultJson,
            String errorMessage,
            String operator,
            LocalDateTime startedAt,
            LocalDateTime finishedAt,
            Long durationMs
    ) {}

    public record BatchProgress(
            String batchId,
            int total,
            int pending,
            int running,
            int success,
            int failed,
            int cancelled,
            boolean finished
    ) {}
}
