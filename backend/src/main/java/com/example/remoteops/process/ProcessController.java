package com.example.remoteops.process;

import com.example.remoteops.common.ApiResponse;
import com.example.remoteops.process.dto.ProcessDtos;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/hosts/{hostId}/processes")
@RequiredArgsConstructor
public class ProcessController {

    private final ProcessService processService;

    @GetMapping
    @PreAuthorize("hasAuthority('ops:process')")
    public ApiResponse<ProcessDtos.ProcessList> list(
            @PathVariable Long hostId,
            @RequestParam(required = false) Long credentialId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "100") int limit) {
        return ApiResponse.ok(processService.list(hostId, credentialId, keyword, limit));
    }

    @DeleteMapping("/{pid}")
    @PreAuthorize("hasAuthority('ops:process')")
    public ApiResponse<ProcessDtos.ProcessActionResult> terminate(
            @PathVariable Long hostId,
            @PathVariable int pid,
            @RequestParam(required = false) Long credentialId,
            @RequestParam(defaultValue = "TERM") String signal) {
        return ApiResponse.ok(processService.terminate(hostId, credentialId, pid, signal));
    }
}
