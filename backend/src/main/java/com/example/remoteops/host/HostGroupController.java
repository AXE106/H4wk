package com.example.remoteops.host;

import com.example.remoteops.common.ApiResponse;
import com.example.remoteops.host.dto.HostDtos;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/host-groups")
@RequiredArgsConstructor
public class HostGroupController {

    private final HostGroupService groupService;

    @GetMapping
    @PreAuthorize("hasAuthority('host:view')")
    public ApiResponse<List<HostDtos.GroupView>> list() {
        return ApiResponse.ok(groupService.list());
    }

    @PostMapping
    @PreAuthorize("hasAuthority('host:edit')")
    public ApiResponse<HostDtos.GroupView> create(@Valid @RequestBody HostDtos.CreateGroupRequest request) {
        return ApiResponse.ok(groupService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('host:edit')")
    public ApiResponse<HostDtos.GroupView> update(@PathVariable Long id,
                                                  @Valid @RequestBody HostDtos.UpdateGroupRequest request) {
        return ApiResponse.ok(groupService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('host:delete')")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        groupService.delete(id);
        return ApiResponse.ok();
    }
}
