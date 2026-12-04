package com.example.remoteops.service;

import com.example.remoteops.common.ApiResponse;
import com.example.remoteops.service.dto.ServiceDtos;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/hosts/{hostId}/services")
@RequiredArgsConstructor
public class SystemServiceController {

    private final SystemServiceManager serviceManager;

    @GetMapping
    @PreAuthorize("hasAuthority('ops:service')")
    public ApiResponse<ServiceDtos.ServiceList> list(
            @PathVariable Long hostId,
            @RequestParam(required = false) Long credentialId,
            @RequestParam(defaultValue = "false") boolean all) {
        return ApiResponse.ok(serviceManager.list(hostId, credentialId, all));
    }

    @PostMapping("/{service}/action")
    @PreAuthorize("hasAuthority('ops:service')")
    public ApiResponse<ServiceDtos.ServiceActionResult> action(
            @PathVariable Long hostId,
            @PathVariable String service,
            @RequestParam(required = false) Long credentialId,
            @RequestParam String action) {
        return ApiResponse.ok(serviceManager.action(hostId, credentialId, service, action));
    }
}
