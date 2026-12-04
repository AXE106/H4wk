package com.example.remoteops.auth;

import com.example.remoteops.audit.AuditService;
import com.example.remoteops.auth.dto.AuthDtos;
import com.example.remoteops.common.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final AuditService auditService;
    private final JwtTokenProvider tokenProvider;
    private final TokenBlacklist tokenBlacklist;

    @PostMapping("/login")
    public ApiResponse<AuthDtos.LoginResponse> login(@Valid @RequestBody AuthDtos.LoginRequest request) {
        return ApiResponse.ok(authService.login(request));
    }

    @GetMapping("/me")
    public ApiResponse<AuthDtos.UserInfo> me(Authentication authentication) {
        return ApiResponse.ok(authService.getUserInfo(authentication.getName()));
    }

    @PostMapping("/change-password")
    public ApiResponse<Void> changePassword(@Valid @RequestBody AuthDtos.ChangePasswordRequest request,
                                            Authentication authentication) {
        authService.changePassword(authentication.getName(),
                request.oldPassword(), request.newPassword());
        return ApiResponse.ok();
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(Authentication authentication, HttpServletRequest request) {
        authService.logout(authentication.getName());
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7).trim();
            tokenBlacklist.revoke(token, tokenProvider.getExpiration(token));
        }
        return ApiResponse.ok();
    }
}
