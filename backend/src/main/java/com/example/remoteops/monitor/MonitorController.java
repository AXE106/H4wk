package com.example.remoteops.monitor;

import com.example.remoteops.common.ApiResponse;
import com.example.remoteops.monitor.dto.MonitorDtos;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/monitor")
@RequiredArgsConstructor
public class MonitorController {

    private final MonitorService monitorService;

    /** 采集主机静态信息（操作系统、CPU 型号、内存、运行时间）。 */
    @GetMapping("/{hostId}/info")
    @PreAuthorize("hasAuthority('ops:monitor')")
    public ApiResponse<MonitorDtos.HostInfo> info(
            @PathVariable Long hostId,
            @RequestParam(required = false) Long credentialId) {
        return ApiResponse.ok(monitorService.hostInfo(hostId, credentialId));
    }

    /** 采集一次资源快照并保存历史。 */
    @PostMapping("/{hostId}/collect")
    @PreAuthorize("hasAuthority('ops:monitor')")
    public ApiResponse<MonitorDtos.MetricSnapshot> collect(
            @PathVariable Long hostId,
            @RequestParam(required = false) Long credentialId) {
        return ApiResponse.ok(monitorService.collect(hostId, credentialId));
    }

    /** 查询历史指标（默认最近 60 条）。 */
    @GetMapping("/{hostId}/history")
    @PreAuthorize("hasAuthority('ops:monitor')")
    public ApiResponse<MonitorDtos.MetricHistory> history(
            @PathVariable Long hostId,
            @RequestParam(defaultValue = "60") int limit) {
        return ApiResponse.ok(monitorService.history(hostId, limit));
    }
}
