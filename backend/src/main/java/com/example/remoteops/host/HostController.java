package com.example.remoteops.host;

import com.example.remoteops.common.ApiResponse;
import com.example.remoteops.common.PageResponse;
import com.example.remoteops.host.dto.HostDtos;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/hosts")
@RequiredArgsConstructor
public class HostController {

    private final HostService hostService;

    @GetMapping
    @PreAuthorize("hasAuthority('host:view')")
    public ApiResponse<PageResponse<HostDtos.HostView>> page(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long groupId,
            @RequestParam(required = false) String status,
            @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
        return ApiResponse.ok(hostService.page(keyword, groupId, status, pageable));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('host:edit')")
    public ApiResponse<HostDtos.HostView> create(@Valid @RequestBody HostDtos.CreateHostRequest request) {
        return ApiResponse.ok(hostService.create(request));
    }

    @PostMapping("/with-credential")
    @PreAuthorize("hasAuthority('host:edit') and hasAuthority('credential:edit')")
    public ApiResponse<HostDtos.HostView> createWithCredential(
            @Valid @RequestBody HostDtos.CreateHostWithCredentialRequest request) {
        return ApiResponse.ok(hostService.createWithCredential(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('host:edit')")
    public ApiResponse<HostDtos.HostView> update(@PathVariable Long id,
                                                 @Valid @RequestBody HostDtos.UpdateHostRequest request) {
        return ApiResponse.ok(hostService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('host:delete')")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        hostService.delete(id);
        return ApiResponse.ok();
    }
}
