package com.example.remoteops.credential;

import com.example.remoteops.common.ApiResponse;
import com.example.remoteops.credential.dto.CredentialDtos;
import com.example.remoteops.ssh.SshConnectionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/hosts/{hostId}/credentials")
@RequiredArgsConstructor
public class CredentialController {

    private final CredentialService credentialService;

    @GetMapping
    @PreAuthorize("hasAuthority('credential:view')")
    public ApiResponse<List<CredentialDtos.CredentialView>> list(@PathVariable Long hostId) {
        return ApiResponse.ok(credentialService.list(hostId));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('credential:edit')")
    public ApiResponse<CredentialDtos.CredentialView> create(
            @PathVariable Long hostId,
            @Valid @RequestBody CredentialDtos.CreateCredentialRequest request) {
        return ApiResponse.ok(credentialService.create(hostId, request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('credential:edit')")
    public ApiResponse<CredentialDtos.CredentialView> update(
            @PathVariable Long hostId,
            @PathVariable Long id,
            @Valid @RequestBody CredentialDtos.UpdateCredentialRequest request) {
        return ApiResponse.ok(credentialService.update(hostId, id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('credential:edit')")
    public ApiResponse<Void> delete(@PathVariable Long hostId, @PathVariable Long id) {
        credentialService.delete(hostId, id);
        return ApiResponse.ok();
    }

    @PostMapping("/{id}/test")
    @PreAuthorize("hasAuthority('ssh:connect')")
    public ApiResponse<SshConnectionService.ConnectionTestResult> test(
            @PathVariable Long hostId, @PathVariable Long id) {
        return ApiResponse.ok(credentialService.test(hostId, id));
    }
}
