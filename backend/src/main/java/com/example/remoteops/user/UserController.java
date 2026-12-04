package com.example.remoteops.user;

import com.example.remoteops.common.ApiResponse;
import com.example.remoteops.common.PageResponse;
import com.example.remoteops.user.dto.UserDtos;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @GetMapping
    @PreAuthorize("hasAuthority('system:user:view')")
    public ApiResponse<PageResponse<UserDtos.UserView>> page(
            @RequestParam(required = false) String keyword,
            @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
        return ApiResponse.ok(userService.page(keyword, pageable));
    }

    @GetMapping("/roles")
    @PreAuthorize("hasAuthority('system:role:view')")
    public ApiResponse<List<UserDtos.RoleView>> roles() {
        return ApiResponse.ok(userService.listRoles());
    }

    @PostMapping
    @PreAuthorize("hasAuthority('system:user:edit')")
    public ApiResponse<UserDtos.UserView> create(@Valid @RequestBody UserDtos.CreateUserRequest request,
                                                   Authentication authentication) {
        requireRoleAssignmentPermission(request.roleCodes(), authentication);
        return ApiResponse.ok(userService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('system:user:edit')")
    public ApiResponse<UserDtos.UserView> update(@PathVariable Long id,
                                                 @Valid @RequestBody UserDtos.UpdateUserRequest request,
                                                 Authentication authentication) {
        requireRoleAssignmentPermission(request.roleCodes(), authentication);
        return ApiResponse.ok(userService.update(id, request));
    }

    private void requireRoleAssignmentPermission(java.util.Set<String> roleCodes, Authentication authentication) {
        if (roleCodes != null && (authentication == null || authentication.getAuthorities().stream()
                .noneMatch(authority -> "system:role:edit".equals(authority.getAuthority())))) {
            throw new AccessDeniedException("无权分配用户角色");
        }
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> delete(@PathVariable Long id) {
        userService.delete(id);
        return ApiResponse.ok();
    }
}
