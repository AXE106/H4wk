package com.example.remoteops.service.dto;

import java.util.List;

/** 系统服务管理 DTO。 */
public final class ServiceDtos {

    private ServiceDtos() {}

    public record ServiceInfo(
            String name,
            String loadState,
            String activeState,
            String subState,
            String description
    ) {}

    public record ServiceList(List<ServiceInfo> services, String hostName, int total) {}

    public record ServiceActionResult(boolean success, String message, String service, String action) {}
}
