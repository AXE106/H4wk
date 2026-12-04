package com.example.remoteops.alert;

import com.example.remoteops.alert.dto.AlertDtos;
import com.example.remoteops.common.ApiResponse;
import com.example.remoteops.common.PageResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/alerts")
@RequiredArgsConstructor
public class AlertController {

    private final AlertService alertService;

    @GetMapping("/summary")
    @PreAuthorize("hasAuthority('alert:view')")
    public ApiResponse<AlertDtos.Summary> summary() {
        return ApiResponse.ok(alertService.summary());
    }

    @GetMapping("/rules")
    @PreAuthorize("hasAuthority('alert:view')")
    public ApiResponse<List<AlertDtos.RuleView>> rules() {
        return ApiResponse.ok(alertService.listRules());
    }

    @PostMapping("/rules")
    @PreAuthorize("hasAuthority('alert:manage')")
    public ApiResponse<AlertDtos.RuleView> createRule(@Valid @RequestBody AlertDtos.RuleRequest request) {
        return ApiResponse.ok(alertService.createRule(request, operator()));
    }

    @PutMapping("/rules/{id}")
    @PreAuthorize("hasAuthority('alert:manage')")
    public ApiResponse<AlertDtos.RuleView> updateRule(@PathVariable Long id,
                                                      @Valid @RequestBody AlertDtos.RuleRequest request) {
        return ApiResponse.ok(alertService.updateRule(id, request, operator()));
    }

    @DeleteMapping("/rules/{id}")
    @PreAuthorize("hasAuthority('alert:manage')")
    public ApiResponse<Void> deleteRule(@PathVariable Long id) {
        alertService.deleteRule(id, operator());
        return ApiResponse.ok(null);
    }

    @GetMapping("/events")
    @PreAuthorize("hasAuthority('alert:view')")
    public ApiResponse<PageResponse<AlertDtos.EventView>> events(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String level,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(alertService.listEvents(status, level, keyword, page, size));
    }

    @PostMapping("/events/{id}/ack")
    @PreAuthorize("hasAuthority('alert:manage')")
    public ApiResponse<AlertDtos.EventView> acknowledge(@PathVariable Long id) {
        return ApiResponse.ok(alertService.acknowledge(id, operator()));
    }

    @PostMapping("/events/{id}/resolve")
    @PreAuthorize("hasAuthority('alert:manage')")
    public ApiResponse<AlertDtos.EventView> resolve(@PathVariable Long id) {
        return ApiResponse.ok(alertService.resolve(id, operator()));
    }

    private String operator() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication == null ? "anonymous" : authentication.getName();
    }
}
