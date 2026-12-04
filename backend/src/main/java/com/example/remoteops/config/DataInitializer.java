package com.example.remoteops.config;

import com.example.remoteops.permission.SysRole;
import com.example.remoteops.permission.RoleRepository;
import com.example.remoteops.user.SysUser;
import com.example.remoteops.user.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitializer implements ApplicationRunner {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.init.admin-password}")
    private String adminPassword;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (userRepository.existsByUsername("admin")) {
            return;
        }
        SysRole adminRole = roleRepository.findByCode("ADMIN")
                .orElseThrow(() -> new IllegalStateException("数据库初始化失败：缺少 ADMIN 角色"));

        SysUser admin = new SysUser();
        admin.setUsername("admin");
        admin.setNickname("系统管理员");
        admin.setEmail("admin@localhost");
        admin.setEnabled(true);
        admin.setPasswordHash(passwordEncoder.encode(adminPassword));
        admin.getRoles().add(adminRole);
        userRepository.save(admin);
        log.info("已创建默认管理员账号（密码来自 ADMIN_PASSWORD 环境变量）");
    }
}
