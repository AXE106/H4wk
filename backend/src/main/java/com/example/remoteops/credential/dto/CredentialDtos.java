package com.example.remoteops.credential.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public final class CredentialDtos {

    private CredentialDtos() {
    }

    public record CredentialView(
            Long id,
            Long hostId,
            String hostName,
            String name,
            String username,
            String authType,
            boolean hasPassphrase,
            boolean verified,
            LocalDateTime createdAt
    ) {
    }

    public record CreateCredentialRequest(
            @NotBlank(message = "凭据名称不能为空")
            @Size(max = 64, message = "凭据名称不能超过 64 个字符")
            String name,
            @NotBlank(message = "SSH 用户名不能为空")
            @Size(max = 64, message = "SSH 用户名不能超过 64 个字符")
            String username,
            @NotBlank(message = "密码或私钥不能为空")
            String secret,
            String passphrase,
            @Pattern(regexp = "PASSWORD|KEY", message = "认证方式必须是 PASSWORD 或 KEY")
            String authType,
            @Size(max = 255, message = "SSH 指纹长度无效")
            String hostFingerprint
    ) {
    }

    public record UpdateCredentialRequest(
            @NotBlank(message = "凭据名称不能为空")
            @Size(max = 64, message = "凭据名称不能超过 64 个字符")
            String name,
            @NotBlank(message = "SSH 用户名不能为空")
            @Size(max = 64, message = "SSH 用户名不能超过 64 个字符")
            String username,
            String secret,
            String passphrase,
            @Pattern(regexp = "PASSWORD|KEY", message = "认证方式必须是 PASSWORD 或 KEY")
            String authType
    ) {
    }
}
