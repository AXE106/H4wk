-- ============================================================
-- 第一阶段：基础框架数据库初始化
-- 用户/角色/权限、主机分组、主机、审计日志
-- ============================================================

CREATE TABLE sys_role (
    id          BIGINT NOT NULL AUTO_INCREMENT,
    code        VARCHAR(64) NOT NULL COMMENT '角色编码',
    name        VARCHAR(64) NOT NULL COMMENT '角色名称',
    description VARCHAR(255) DEFAULT NULL,
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_role_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='角色';

CREATE TABLE sys_permission (
    id          BIGINT NOT NULL AUTO_INCREMENT,
    code        VARCHAR(80) NOT NULL COMMENT '权限编码',
    name        VARCHAR(64) NOT NULL COMMENT '权限名称',
    description VARCHAR(255) DEFAULT NULL,
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_permission_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='权限';

CREATE TABLE sys_user (
    id            BIGINT NOT NULL AUTO_INCREMENT,
    username      VARCHAR(64) NOT NULL COMMENT '登录账号',
    password_hash VARCHAR(255) NOT NULL COMMENT 'BCrypt 哈希',
    nickname      VARCHAR(64) DEFAULT NULL,
    email         VARCHAR(128) DEFAULT NULL,
    enabled       TINYINT(1) NOT NULL DEFAULT 1,
    created_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_user_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户';

CREATE TABLE sys_user_role (
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    PRIMARY KEY (user_id, role_id),
    KEY idx_sys_user_role_role (role_id),
    CONSTRAINT fk_sys_user_role_user FOREIGN KEY (user_id) REFERENCES sys_user (id) ON DELETE CASCADE,
    CONSTRAINT fk_sys_user_role_role FOREIGN KEY (role_id) REFERENCES sys_role (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户-角色关联';

CREATE TABLE sys_role_permission (
    role_id       BIGINT NOT NULL,
    permission_id BIGINT NOT NULL,
    PRIMARY KEY (role_id, permission_id),
    KEY idx_sys_role_permission_perm (permission_id),
    CONSTRAINT fk_sys_role_permission_role FOREIGN KEY (role_id) REFERENCES sys_role (id) ON DELETE CASCADE,
    CONSTRAINT fk_sys_role_permission_perm FOREIGN KEY (permission_id) REFERENCES sys_permission (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='角色-权限关联';

CREATE TABLE host_group (
    id          BIGINT NOT NULL AUTO_INCREMENT,
    name        VARCHAR(64) NOT NULL COMMENT '分组名称',
    description VARCHAR(255) DEFAULT NULL,
    color       VARCHAR(16) DEFAULT '#409EFF' COMMENT '标识色',
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_host_group_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='主机分组';

CREATE TABLE managed_host (
    id          BIGINT NOT NULL AUTO_INCREMENT,
    name        VARCHAR(64) NOT NULL COMMENT '主机别名',
    hostname    VARCHAR(255) NOT NULL COMMENT 'IP 或域名',
    port        INT NOT NULL DEFAULT 22 COMMENT 'SSH 端口',
    username    VARCHAR(64) DEFAULT NULL COMMENT 'SSH 用户名（凭据在第二阶段加密存储）',
    auth_type   VARCHAR(16) NOT NULL DEFAULT 'PASSWORD' COMMENT 'PASSWORD / KEY',
    os_type     VARCHAR(32) DEFAULT NULL COMMENT 'LINUX / WINDOWS / UNKNOWN',
    description VARCHAR(255) DEFAULT NULL,
    status      VARCHAR(16) NOT NULL DEFAULT 'UNKNOWN' COMMENT 'UNKNOWN / ONLINE / OFFLINE',
    tags        VARCHAR(255) DEFAULT NULL COMMENT '逗号分隔标签',
    group_id    BIGINT DEFAULT NULL,
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_managed_host_group (group_id),
    CONSTRAINT fk_managed_host_group FOREIGN KEY (group_id) REFERENCES host_group (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='受管主机';

CREATE TABLE audit_log (
    id         BIGINT NOT NULL AUTO_INCREMENT,
    username   VARCHAR(64) DEFAULT NULL,
    operation  VARCHAR(80) NOT NULL COMMENT '操作类型',
    resource   VARCHAR(128) DEFAULT NULL COMMENT '操作对象',
    detail     TEXT DEFAULT NULL COMMENT '操作详情',
    client_ip  VARCHAR(64) DEFAULT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_audit_log_created (created_at),
    KEY idx_audit_log_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='操作审计日志';

-- ---------- 初始角色与权限 ----------
INSERT INTO sys_permission (code, name, description) VALUES
    ('system:user:view',   '查看用户',   '查看用户列表'),
    ('system:user:edit',   '管理用户',   '创建、修改、删除用户'),
    ('system:role:view',   '查看角色',   '查看角色与权限'),
    ('host:view',          '查看主机',   '查看主机与分组'),
    ('host:edit',          '管理主机',   '创建、修改主机'),
    ('host:delete',        '删除主机',   '删除主机与分组'),
    ('session:view',       '查看会话',   '查看 SSH 会话'),
    ('audit:view',         '查看审计',   '查看操作审计日志');

INSERT INTO sys_role (code, name, description) VALUES
    ('ADMIN', '系统管理员', '拥有全部权限'),
    ('OPS',   '运维工程师', '主机与会话运维权限');

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id FROM sys_role r CROSS JOIN sys_permission p WHERE r.code = 'ADMIN';

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id FROM sys_role r CROSS JOIN sys_permission p
WHERE r.code = 'OPS' AND p.code IN ('host:view', 'session:view', 'audit:view');
