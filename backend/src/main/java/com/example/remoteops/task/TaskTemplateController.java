package com.example.remoteops.task;

import com.example.remoteops.common.ApiResponse;
import com.example.remoteops.task.dto.TaskDtos;
import com.example.remoteops.task.dto.TaskTemplateDtos;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/task-templates")
@RequiredArgsConstructor
public class TaskTemplateController {

    private final TaskTemplateService templateService;

    @GetMapping
    @PreAuthorize("hasAuthority('template:view')")
    public ApiResponse<List<TaskTemplateDtos.TemplateView>> list() {
        return ApiResponse.ok(templateService.list());
    }

    @PostMapping
    @PreAuthorize("hasAuthority('template:manage')")
    public ApiResponse<TaskTemplateDtos.TemplateView> create(
            @Valid @RequestBody TaskTemplateDtos.TemplateRequest request) {
        return ApiResponse.ok(templateService.create(request, operator()));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('template:manage')")
    public ApiResponse<TaskTemplateDtos.TemplateView> update(
            @PathVariable Long id, @Valid @RequestBody TaskTemplateDtos.TemplateRequest request) {
        return ApiResponse.ok(templateService.update(id, request, operator()));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('template:manage')")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        templateService.delete(id, operator());
        return ApiResponse.ok(null);
    }

    @PostMapping("/{id}/run")
    @PreAuthorize("hasAuthority('task:run')")
    public ApiResponse<TaskDtos.BatchSubmitResponse> run(@PathVariable Long id,
                                                         HttpServletRequest httpRequest) {
        return ApiResponse.ok(templateService.run(id, operator(), clientIp(httpRequest)));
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
