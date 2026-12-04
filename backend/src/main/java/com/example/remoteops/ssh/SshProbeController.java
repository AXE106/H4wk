package com.example.remoteops.ssh;

import com.example.remoteops.common.ApiResponse;
import com.example.remoteops.credential.CredentialEncryptionService;
import com.example.remoteops.credential.HostCredential;
import com.example.remoteops.host.ManagedHost;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Stateless SSH probe used by the combined "add host" form.
 * It reuses SshConnectionService and persists nothing, so a failed test never
 * leaves a half-created host or credential behind.
 */
@RestController
@RequestMapping("/api/ssh")
@RequiredArgsConstructor
public class SshProbeController {

    private final SshConnectionService ssh;
    private final CredentialEncryptionService encryption;

    @PostMapping("/probe")
    @PreAuthorize("hasAuthority('ssh:connect')")
    public ApiResponse<SshConnectionService.ConnectionTestResult> probe(@Valid @RequestBody ProbeRequest request) {
        String authType = request.authType() == null || request.authType().isBlank()
                ? "PASSWORD" : request.authType();

        ManagedHost host = new ManagedHost();
        host.setName(request.name() == null ? "probe" : request.name());
        host.setHostname(request.hostname());
        host.setPort(request.port() == null ? 22 : request.port());
        host.setAuthType(authType);

        HostCredential credential = new HostCredential();
        credential.setHost(host);
        credential.setName("probe");
        credential.setUsername(request.username());
        credential.setAuthType(authType);
        credential.setSecretCipher(encryption.encrypt(request.secret()));
        credential.setPassphraseCipher(encryption.encrypt(request.passphrase()));

        return ApiResponse.ok(ssh.test(host, credential));
    }

    public record ProbeRequest(
            String name,
            @NotBlank(message = "主机地址不能为空") String hostname,
            @Min(value = 1, message = "端口必须在 1 到 65535 之间")
            @Max(value = 65535, message = "端口必须在 1 到 65535 之间") Integer port,
            @NotBlank(message = "SSH 用户名不能为空") String username,
            @Pattern(regexp = "PASSWORD|KEY", message = "认证方式必须是 PASSWORD 或 KEY") String authType,
            @NotBlank(message = "密码或私钥不能为空") String secret,
            String passphrase
    ) {
    }
}
