package com.example.remoteops.host.dto;

import com.example.remoteops.credential.dto.CredentialDtos;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public final class HostDtos {

    private HostDtos() {
    }

    public record GroupView(
            Long id,
            String name,
            String description,
            String color,
            long hostCount
    ) {
    }

    public record CreateGroupRequest(
            @NotBlank(message = "分组名称不能为空") String name,
            String description,
            String color
    ) {
    }

    public record UpdateGroupRequest(
            @NotBlank(message = "分组名称不能为空") String name,
            String description,
            String color
    ) {
    }

    public record HostView(
            Long id,
            String name,
            String hostname,
            Integer port,
            String username,
            String authType,
            String osType,
            String description,
            String status,
            String tags,
            Long groupId,
            String groupName
    ) {
    }

    public record CreateHostRequest(
            @NotBlank(message = "主机名称不能为空") String name,
            @NotBlank(message = "主机地址不能为空")
            @Pattern(regexp = "^[A-Za-z0-9._-]+$", message = "主机地址必须是 IP 地址或域名")
            String hostname,
            @Min(value = 1, message = "端口必须在 1 到 65535 之间") @Max(value = 65535, message = "端口必须在 1 到 65535 之间")
            Integer port,
            String username,
            @Pattern(regexp = "PASSWORD|KEY", message = "认证方式必须是 PASSWORD 或 KEY")
            String authType,
            @Pattern(regexp = "LINUX|WINDOWS|UNKNOWN", message = "操作系统类型无效")
            String osType,
            String description,
            String tags,
            Long groupId
    ) {
    }

    /** 主机与其首个 SSH 凭据在同一个数据库事务中创建。 */
    public record CreateHostWithCredentialRequest(
            @NotNull(message = "主机信息不能为空") @Valid CreateHostRequest host,
            @NotNull(message = "SSH 凭据不能为空") @Valid CredentialDtos.CreateCredentialRequest credential
    ) {
    }

    public record UpdateHostRequest(
            @NotBlank(message = "主机名称不能为空") String name,
            @NotBlank(message = "主机地址不能为空")
            @Pattern(regexp = "^[A-Za-z0-9._-]+$", message = "主机地址必须是 IP 地址或域名")
            String hostname,
            @Min(value = 1, message = "端口必须在 1 到 65535 之间") @Max(value = 65535, message = "端口必须在 1 到 65535 之间")
            Integer port,
            String username,
            String authType,
            String osType,
            String description,
            String status,
            String tags,
            Long groupId
    ) {
    }

    public record DashboardStats(
            long totalHosts,
            long onlineHosts,
            long totalGroups,
            long totalUsers,
            long auditToday,
            long activeSessions,
            long activeAlerts,
            long offlineHosts,
            long unknownHosts
    ) {
    }
}
