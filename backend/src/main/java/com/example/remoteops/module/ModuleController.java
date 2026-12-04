package com.example.remoteops.module;

import com.example.remoteops.common.ApiResponse;
import com.example.remoteops.credential.CredentialService;
import com.example.remoteops.host.HostRepository;
import com.example.remoteops.module.dto.ModuleDtos;
import com.example.remoteops.ssh.SshConnectionService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/modules")
@RequiredArgsConstructor
public class ModuleController {

    private final OperationModuleRegistry registry;
    private final HostRepository hostRepository;
    private final CredentialService credentialService;
    private final SshConnectionService connectionService;

    @GetMapping
    @PreAuthorize("hasAuthority('ops:monitor')")
    public ApiResponse<List<ModuleDtos.ModuleView>> list() {
        return ApiResponse.ok(registry.all().values().stream()
                .map(m -> new ModuleDtos.ModuleView(m.code(), m.name(), m.description(),
                        m.supportedOs(), m.riskLevel(), m.parameters()))
                .toList());
    }

    @PostMapping("/{code}/run")
    @PreAuthorize("hasAuthority('ssh:connect')")
    public ApiResponse<ModuleDtos.ModuleRunResult> run(
            @PathVariable String code,
            @RequestParam Long hostId,
            @RequestParam(required = false) Long credentialId,
            @RequestBody(required = false) Map<String, String> params) {
        OperationModule module = registry.require(code);
        Object result = module.execute(hostId, credentialId, params,
                hostRepository, credentialService, connectionService);
        return ApiResponse.ok(new ModuleDtos.ModuleRunResult(code, module.name(), result, true));
    }
}
