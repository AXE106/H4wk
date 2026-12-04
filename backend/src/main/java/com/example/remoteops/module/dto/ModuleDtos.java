package com.example.remoteops.module.dto;

import java.util.List;

/** 运维模块中心 DTO。 */
public final class ModuleDtos {

    private ModuleDtos() {}

    public record ModuleView(
            String code,
            String name,
            String description,
            String supportedOs,
            String riskLevel,
            List<String> parameters
    ) {}

    public record ModuleRunResult(
            String code,
            String moduleName,
            Object result,
            boolean success
    ) {}
}
