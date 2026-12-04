package com.example.remoteops.session.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;

public final class SessionDtos {

    private SessionDtos() {
    }

    public record CreateSessionRequest(
            @NotNull(message = "主机 ID 不能为空") Long hostId,
            Long credentialId,
            @Min(value = 20, message = "列数不能小于 20") @Max(value = 500, message = "列数不能大于 500")
            Integer columns,
            @Min(value = 5, message = "行数不能小于 5") @Max(value = 200, message = "行数不能大于 200")
            Integer rows
    ) {
    }

    public record SessionView(
            String uuid,
            Long hostId,
            String hostName,
            String hostname,
            String platformUser,
            String status,
            LocalDateTime startedAt,
            LocalDateTime lastActiveAt,
            LocalDateTime endedAt,
            String clientIp
    ) {
    }
}
