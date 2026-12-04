package com.example.remoteops.session;

import com.example.remoteops.common.ApiResponse;
import com.example.remoteops.common.PageResponse;
import com.example.remoteops.session.dto.SessionDtos;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/sessions")
@RequiredArgsConstructor
public class SessionController {

    private final SessionService sessionService;

    @GetMapping("/active")
    @PreAuthorize("hasAuthority('session:view')")
    public ApiResponse<List<SessionDtos.SessionView>> active(Authentication authentication) {
        return ApiResponse.ok(sessionService.listActive(authentication.getName()));
    }

    @GetMapping("/history")
    @PreAuthorize("hasAuthority('session:view')")
    public ApiResponse<PageResponse<SessionDtos.SessionView>> history(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(sessionService.history(status, page, size));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('ssh:connect')")
    public ApiResponse<SessionDtos.SessionView> create(
            @Valid @RequestBody SessionDtos.CreateSessionRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest) {
        var session = sessionService.create(request, authentication.getName(), clientIp(httpRequest));
        var now = java.time.LocalDateTime.now();
        return ApiResponse.ok(new SessionDtos.SessionView(
                session.uuid(), request.hostId(), session.hostName(), null,
                session.owner(), "ACTIVE", now, session.lastActiveAt(), null, clientIp(httpRequest)));
    }

    @PostMapping("/{uuid}/reconnect")
    @PreAuthorize("hasAuthority('ssh:connect')")
    public ApiResponse<SessionDtos.SessionView> reconnect(@PathVariable String uuid, Authentication authentication) {
        var session = sessionService.reconnect(uuid, authentication.getName());
        return ApiResponse.ok(new SessionDtos.SessionView(
                session.uuid(), null, session.hostName(), null,
                session.owner(), "ACTIVE", java.time.LocalDateTime.now(),
                session.lastActiveAt(), null, null));
    }

    @DeleteMapping("/{uuid}")
    @PreAuthorize("hasAuthority('ssh:connect')")
    public ApiResponse<Void> close(@PathVariable String uuid, Authentication authentication) {
        sessionService.close(uuid, authentication.getName(), false);
        return ApiResponse.ok();
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        return forwarded != null && !forwarded.isBlank()
                ? forwarded.split(",")[0].trim()
                : request.getRemoteAddr();
    }
}
