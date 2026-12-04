package com.example.remoteops.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

public final class UserDtos {

    private UserDtos() {
    }

    public record RoleView(
            Long id,
            String code,
            String name,
            String description
    ) {
    }

    public record UserView(
            Long id,
            String username,
            String nickname,
            String email,
            Boolean enabled,
            List<String> roles,
            LocalDateTime createdAt
    ) {
    }

    public record CreateUserRequest(
            @NotBlank(message = "用户名不能为空")
            @Size(min = 3, max = 64, message = "用户名长度必须在 3 到 64 之间")
            String username,
            @NotBlank(message = "密码不能为空")
            @Size(min = 8, max = 64, message = "密码长度必须在 8 到 64 之间")
            String password,
            String nickname,
            @Email(message = "邮箱格式不正确") String email,
            Boolean enabled,
            Set<String> roleCodes
    ) {
    }

    public record UpdateUserRequest(
            String nickname,
            @Email(message = "邮箱格式不正确") String email,
            Boolean enabled,
            Set<String> roleCodes,
            String password
    ) {
    }
}
