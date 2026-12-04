package com.example.remoteops.process.dto;

import java.util.List;

/** 进程管理 DTO。 */
public final class ProcessDtos {

    private ProcessDtos() {}

    public record ProcessInfo(
            int pid,
            String user,
            double cpu,
            double mem,
            String command
    ) {}

    public record ProcessList(List<ProcessInfo> processes, String hostName, int total) {}

    public record ProcessActionResult(boolean success, String message) {}
}
