package com.example.remoteops.user;

import com.example.remoteops.audit.AuditService;
import com.example.remoteops.common.BusinessException;
import com.example.remoteops.common.PageResponse;
import com.example.remoteops.permission.SysRole;
import com.example.remoteops.permission.RoleRepository;
import com.example.remoteops.user.dto.UserDtos;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public PageResponse<UserDtos.UserView> page(String keyword, Pageable pageable) {
        Page<UserDtos.UserView> page = userRepository.search(keyword, pageable).map(this::toView);
        return PageResponse.from(page);
    }

    @Transactional(readOnly = true)
    public List<UserDtos.RoleView> listRoles() {
        return roleRepository.findAll().stream()
                .map(role -> new UserDtos.RoleView(role.getId(), role.getCode(),
                        role.getName(), role.getDescription()))
                .toList();
    }

    @Transactional
    public UserDtos.UserView create(UserDtos.CreateUserRequest request) {
        if (userRepository.existsByUsername(request.username())) {
            throw BusinessException.conflict("用户名已存在");
        }
        SysUser user = new SysUser();
        user.setUsername(request.username());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setNickname(request.nickname());
        user.setEmail(request.email());
        user.setEnabled(request.enabled() == null || request.enabled());
        user.getRoles().addAll(resolveRoles(request.roleCodes()));

        SysUser saved = userRepository.save(user);
        auditService.record("USER_CREATE", "sys_user", "创建用户" + request.username());
        return toView(saved);
    }

    @Transactional
    public UserDtos.UserView update(Long id, UserDtos.UpdateUserRequest request) {
        SysUser user = userRepository.findById(id)
                .orElseThrow(() -> BusinessException.notFound("用户"));
        if (request.nickname() != null) user.setNickname(request.nickname());
        if (request.email() != null) user.setEmail(request.email());
        if (request.enabled() != null) user.setEnabled(request.enabled());
        if (request.password() != null && !request.password().isBlank()) {
            user.setPasswordHash(passwordEncoder.encode(request.password()));
        }
        if (request.roleCodes() != null) {
            user.getRoles().clear();
            user.getRoles().addAll(resolveRoles(request.roleCodes()));
        }
        userRepository.save(user);
        auditService.record("USER_UPDATE", "sys_user", "更新用户" + user.getUsername());
        return toView(user);
    }

    @Transactional
    public void delete(Long id) {
        SysUser user = userRepository.findById(id)
                .orElseThrow(() -> BusinessException.notFound("用户"));
        if ("admin".equals(user.getUsername())) {
            throw BusinessException.forbidden("The built-in administrator account cannot be deleted");
        }
        userRepository.delete(user);
        auditService.record("USER_DELETE", "sys_user", "删除用户" + user.getUsername());
    }

    private Set<SysRole> resolveRoles(Set<String> codes) {
        Set<SysRole> roles = new LinkedHashSet<>();
        if (codes == null || codes.isEmpty()) {
            roleRepository.findByCode("OPS").ifPresent(roles::add);
        } else {
            for (String code : codes) {
                roleRepository.findByCode(code).ifPresent(roles::add);
            }
        }
        if (roles.isEmpty()) {
            throw new BusinessException(400, "未找到有效角色");
        }
        return roles;
    }

    private UserDtos.UserView toView(SysUser user) {
        List<String> roles = user.getRoles().stream().map(SysRole::getCode).toList();
        return new UserDtos.UserView(user.getId(), user.getUsername(), user.getNickname(),
                user.getEmail(), user.getEnabled(), roles, user.getCreatedAt());
    }
}
