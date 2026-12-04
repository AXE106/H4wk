package com.example.remoteops.audit;

import com.example.remoteops.audit.dto.AuditDtos;
import com.example.remoteops.common.ApiResponse;
import com.example.remoteops.common.PageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/audit-logs")
@RequiredArgsConstructor
public class AuditController {

    private final AuditLogRepository auditLogRepository;

    @GetMapping
    @PreAuthorize("hasAuthority('audit:view')")
    public ApiResponse<PageResponse<AuditDtos.AuditLogView>> page(
            @RequestParam(required = false) String username,
            @RequestParam(required = false) String operation,
            @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
        Page<AuditDtos.AuditLogView> page = auditLogRepository.search(username, operation, pageable)
                .map(log -> new AuditDtos.AuditLogView(log.getId(), log.getUsername(), log.getOperation(),
                        log.getResource(), log.getDetail(), log.getClientIp(), log.getCreatedAt()));
        return ApiResponse.ok(PageResponse.from(page));
    }
}
