package com.example.remoteops.task;

import com.example.remoteops.common.ApiResponse;
import com.example.remoteops.common.PageResponse;
import com.example.remoteops.task.dto.TaskDtos;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/tasks")
@RequiredArgsConstructor
public class TaskController {

    private final TaskService taskService;

    @PostMapping("/batch")
    @PreAuthorize("hasAuthority('task:run')")
    public ApiResponse<TaskDtos.BatchSubmitResponse> submit(
            @RequestBody TaskDtos.BatchSubmitRequest request,
            HttpServletRequest httpRequest) {
        return ApiResponse.ok(taskService.submit(request, operator(), clientIp(httpRequest)));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('task:view')")
    public ApiResponse<PageResponse<TaskDtos.TaskView>> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String moduleCode,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(taskService.list(status, moduleCode, keyword, page, size));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('task:view')")
    public ApiResponse<TaskDtos.TaskDetail> detail(@PathVariable Long id) {
        return ApiResponse.ok(taskService.detail(id));
    }

    @GetMapping("/batch/{batchId}/progress")
    @PreAuthorize("hasAuthority('task:view')")
    public ApiResponse<TaskDtos.BatchProgress> progress(@PathVariable String batchId) {
        return ApiResponse.ok(taskService.progress(batchId));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('task:cancel')")
    public ApiResponse<Void> cancel(@PathVariable Long id) {
        taskService.cancel(id, operator());
        return ApiResponse.ok(null);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('task:cancel')")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        taskService.deleteHistory(id);
        return ApiResponse.ok(null);
    }

    private String operator() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication == null ? "anonymous" : authentication.getName();
    }

    private String clientIp(HttpServletRequest request) {
        String ip = request.getRemoteAddr();
        return ip == null || ip.length() > 64 ? null : ip;
    }
}
