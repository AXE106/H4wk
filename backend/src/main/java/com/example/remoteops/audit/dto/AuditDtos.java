package com.example.remoteops.audit.dto;

import java.time.LocalDateTime;

public final class AuditDtos {

    private AuditDtos() {
    }

    public record AuditLogView(
            Long id,
            String username,
            String operation,
            String resource,
            String detail,
            String clientIp,
            LocalDateTime createdAt
    ) {
    }
}
