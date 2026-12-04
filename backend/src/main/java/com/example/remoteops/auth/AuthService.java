package com.example.remoteops.auth;

import com.example.remoteops.audit.AuditService;
import com.example.remoteops.auth.dto.AuthDtos;
import com.example.remoteops.common.BusinessException;
import com.example.remoteops.permission.SysPermission;
import com.example.remoteops.permission.SysRole;
import com.example.remoteops.user.SysUser;
import com.example.remoteops.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final AuthenticationProvider authenticationProvider;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider tokenProvider;
    private final AuditService auditService;

    public AuthDtos.LoginResponse login(AuthDtos.LoginRequest request) {
        Authentication authentication;
        try {
            authentication = authenticationProvider.authenticate(
                    new UsernamePasswordAuthenticationToken(request.username(), request.password()));
        } catch (AuthenticationException ex) {
            throw new BusinessException(401, "用户名或密码错误");
        }

        UserDetails principal = (UserDetails) authentication.getPrincipal();
        SysUser user = userRepository.findByUsername(principal.getUsername())
                .orElseThrow(() -> BusinessException.notFound("用户"));

        List<String> authorities = principal.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority).toList();
        String token = tokenProvider.generateToken(user.getUsername(), authorities);

        // 登录时 SecurityContext 尚未建立，用 recordAs 显式写入真实用户名，
        // 否则 getName() 会返回 anonymousUser 污染审计数据
        auditService.recordAs(user.getUsername(), "LOGIN", "auth", "用户登录" + user.getUsername());
        return new AuthDtos.LoginResponse(token, "Bearer",
                tokenProvider.getExpirationMs(), toUserInfo(user));
    }

    @Transactional(readOnly = true)
    public AuthDtos.UserInfo getUserInfo(String username) {
        SysUser user = userRepository.findByUsername(username)
                .orElseThrow(() -> BusinessException.notFound("用户"));
        return toUserInfo(user);
    }

    @Transactional
    public void changePassword(String username, String oldPassword, String newPassword) {
        SysUser user = userRepository.findByUsername(username)
                .orElseThrow(() -> BusinessException.notFound("用户"));
        if (!passwordEncoder.matches(oldPassword, user.getPasswordHash())) {
            throw new BusinessException(400, "当前密码不正确");
        }
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw new BusinessException(400, "新密码不能与当前密码相同");
        }
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        userRepository.save(user);
        auditService.record("CHANGE_PASSWORD", "auth", "密码已修改" + username);
    }

    public void logout(String username) {
        auditService.record("LOGOUT", "auth", "用户退出" + username);
    }

    private AuthDtos.UserInfo toUserInfo(SysUser user) {
        List<String> roles = user.getRoles().stream().map(SysRole::getCode).toList();
        List<String> permissions = user.getRoles().stream()
                .flatMap(role -> role.getPermissions().stream())
                .map(SysPermission::getCode)
                .distinct()
                .toList();
        return new AuthDtos.UserInfo(user.getId(), user.getUsername(), user.getNickname(),
                user.getEmail(), roles, permissions);
    }
}
