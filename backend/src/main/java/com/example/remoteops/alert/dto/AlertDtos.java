package com.example.remoteops.alert.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;
import java.util.List;

/** 第六阶段告警中心 DTO。 */
public final class AlertDtos {

    private AlertDtos() {}

    public record RuleRequest(
            @NotBlank(message = "规则名称不能为空") String name,
            Long hostId,
            @NotBlank(message = "请选择监控指标") String metric,
            @NotBlank(message = "请选择比较方式") String comparator,
            @NotNull(message = "阈值不能为空") Double threshold,
            @NotBlank(message = "请选择告警级别") String level,
            Boolean enabled,
            Integer silenceMinutes,
            String description
    ) {}

    public record RuleView(
            Long id,
            String name,
            Long hostId,
            String hostName,
            String metric,
            String comparator,
            double threshold,
            String level,
            boolean enabled,
            int silenceMinutes,
            String description,
            String createdBy,
            LocalDateTime createdAt,
            LocalDateTime updatedAt
    ) {}

    public record EventView(
            Long id,
            Long ruleId,
            String ruleName,
            Long hostId,
            String hostName,
            String metric,
            String comparator,
            double threshold,
            Double actualValue,
            String level,
            String message,
            String status,
            LocalDateTime triggeredAt,
            LocalDateTime lastSeenAt,
            LocalDateTime acknowledgedAt,
            String acknowledgedBy,
            LocalDateTime resolvedAt,
            String resolvedBy
    ) {}

    public record Summary(
            long activeTotal,
            long critical,
            long warning,
            long info,
            long firing,
            long acknowledged,
            long totalRules,
            long enabledRules,
            List<EventView> recent
    ) {}
}
