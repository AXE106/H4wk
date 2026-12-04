package com.example.remoteops.audit;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditLogRepository auditLogRepository;

    public void record(String operation, String resource, String detail) {
        AuditLog log = new AuditLog();
        log.setUsername(currentUsername());
        log.setOperation(operation);
        log.setResource(resource);
        log.setDetail(detail);
        log.setClientIp(clientIp());
        auditLogRepository.save(log);
    }

    /** 供异步任务显式指定操作人：异步线程没有 SecurityContext 与请求上下文。 */
    public void recordAs(String username, String operation, String resource, String detail) {
        AuditLog log = new AuditLog();
        log.setUsername(username == null ? "anonymous" : username);
        log.setOperation(operation);
        log.setResource(resource);
        log.setDetail(detail);
        log.setClientIp(null);
        auditLogRepository.save(log);
    }

    private String currentUsername() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication == null ? "anonymous" : authentication.getName();
    }

    private String clientIp() {
        try {
            if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
                HttpServletRequest request = attributes.getRequest();
                String forwarded = request.getHeader("X-Forwarded-For");
                if (forwarded != null && !forwarded.isBlank()) {
                    return forwarded.split(",")[0].trim();
                }
                return request.getRemoteAddr();
            }
        } catch (Exception ignored) {
            // Ignore when no request context exists (async tasks)
        }
        return null;
    }
}
