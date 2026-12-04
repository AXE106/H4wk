package com.example.remoteops.common;

import com.example.remoteops.alert.AlertEventRepository;
import com.example.remoteops.audit.AuditLogRepository;
import com.example.remoteops.host.dto.HostDtos;
import com.example.remoteops.host.HostGroupRepository;
import com.example.remoteops.host.HostRepository;
import com.example.remoteops.session.SessionService;
import com.example.remoteops.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final HostRepository hostRepository;
    private final HostGroupRepository groupRepository;
    private final UserRepository userRepository;
    private final AuditLogRepository auditLogRepository;
    private final SessionService sessionService;
    private final AlertEventRepository alertEventRepository;

    @GetMapping("/stats")
    @PreAuthorize("isAuthenticated()")
    public ApiResponse<HostDtos.DashboardStats> stats(org.springframework.security.core.Authentication authentication) {
        // 主机状态三态来自真实 SSH 连接测试/指标采集回写：
        // ONLINE=最近探测成功，OFFLINE=最近探测失败，UNKNOWN=从未探测
        boolean canViewHosts = has(authentication, "host:view");
        return ApiResponse.ok(new HostDtos.DashboardStats(
                canViewHosts ? hostRepository.count() : 0,
                canViewHosts ? hostRepository.countByStatus("ONLINE") : 0,
                canViewHosts ? groupRepository.count() : 0,
                has(authentication, "system:user:view") ? userRepository.count() : 0,
                has(authentication, "audit:view") ? auditLogRepository.countSince(LocalDate.now().atStartOfDay()) : 0,
                has(authentication, "session:view") ? sessionService.activeCount(authentication.getName()) : 0,
                has(authentication, "alert:view") ? alertEventRepository.countByStatusIn(List.of("FIRING", "ACKNOWLEDGED")) : 0,
                canViewHosts ? hostRepository.countByStatus("OFFLINE") : 0,
                canViewHosts ? hostRepository.countByStatus("UNKNOWN") : 0
        ));
    }

    private boolean has(org.springframework.security.core.Authentication authentication, String permission) {
        return authentication != null && authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(permission::equals);
    }
}
