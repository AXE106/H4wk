package com.example.remoteops.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record LoginRequest(
            @NotBlank(message = "用户名不能为空")
            String username,
            @NotBlank(message = "密码不能为空")
            String password
    ) {
    }

    public record LoginResponse(
            String token,
            String tokenType,
            long expiresIn,
            UserInfo user
    ) {
    }

    public record UserInfo(
            Long id,
            String username,
            String nickname,
            String email,
            java.util.List<String> roles,
            java.util.List<String> permissions
    ) {
    }

    public record ChangePasswordRequest(
            @NotBlank(message = "当前密码不能为空") String oldPassword,
            @NotBlank(message = "新密码不能为空")
            @Size(min = 8, max = 64, message = "新密码长度必须在 8 到 64 之间")
            String newPassword
    ) {
    }
}
