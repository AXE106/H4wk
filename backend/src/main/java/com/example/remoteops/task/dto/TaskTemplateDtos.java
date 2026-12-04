package com.example.remoteops.task.dto;

import jakarta.validation.constraints.NotBlank;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** 第六阶段任务模板 DTO。 */
public final class TaskTemplateDtos {

    private TaskTemplateDtos() {}

    public record TemplateRequest(
            @NotBlank(message = "模板名称不能为空") String name,
            @NotBlank(message = "请选择运维模块") String moduleCode,
            List<Long> hostIds,
            Map<String, String> params,
            String description
    ) {}

    public record TemplateView(
            Long id,
            String name,
            String moduleCode,
            String moduleName,
            Map<String, String> params,
            List<Long> hostIds,
            List<String> hostNames,
            String description,
            String createdBy,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {}
}
