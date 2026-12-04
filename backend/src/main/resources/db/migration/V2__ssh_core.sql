-- ============================================================
-- Phase 2: SSH credentials, connection sessions and permissions
-- ============================================================

CREATE TABLE host_credential (
    id                 BIGINT NOT NULL AUTO_INCREMENT,
    host_id            BIGINT NOT NULL COMMENT 'Owner host',
    name               VARCHAR(64) NOT NULL COMMENT 'Credential label',
    username           VARCHAR(64) NOT NULL COMMENT 'SSH login user',
    auth_type          VARCHAR(16) NOT NULL DEFAULT 'PASSWORD' COMMENT 'PASSWORD / KEY',
    secret_cipher      TEXT NOT NULL COMMENT 'AES-GCM encrypted password or private key',
    passphrase_cipher  TEXT DEFAULT NULL COMMENT 'AES-GCM encrypted key passphrase',
    host_fingerprint   VARCHAR(255) DEFAULT NULL COMMENT 'TOFU host key fingerprint',
    created_at         DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at         DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_host_credential_host (host_id),
    UNIQUE KEY uk_host_credential_host_name (host_id, name),
    CONSTRAINT fk_host_credential_host FOREIGN KEY (host_id) REFERENCES managed_host (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='SSH credentials (secrets encrypted)';

CREATE TABLE ssh_session_record (
    id             BIGINT NOT NULL AUTO_INCREMENT,
    session_uuid   VARCHAR(64) NOT NULL COMMENT 'Runtime session id',
    host_id        BIGINT NOT NULL,
    credential_id  BIGINT DEFAULT NULL,
    username       VARCHAR(64) NOT NULL COMMENT 'Platform user who opened the session',
    client_ip      VARCHAR(64) DEFAULT NULL,
    status         VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE / CLOSED / FAILED',
    started_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ended_at       DATETIME DEFAULT NULL,
    closed_by      VARCHAR(64) DEFAULT NULL,
    error_message  VARCHAR(255) DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_ssh_session_uuid (session_uuid),
    KEY idx_ssh_session_status (status),
    KEY idx_ssh_session_started (started_at),
    CONSTRAINT fk_ssh_session_host FOREIGN KEY (host_id) REFERENCES managed_host (id) ON DELETE CASCADE,
    CONSTRAINT fk_ssh_session_credential FOREIGN KEY (credential_id) REFERENCES host_credential (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='SSH session history';

INSERT INTO sys_permission (code, name, description) VALUES
    ('credential:view',  'View credentials',  'List SSH credentials (secrets are never returned)'),
    ('credential:edit',  'Manage credentials', 'Create, update and delete SSH credentials'),
    ('ssh:connect',      'Open SSH sessions',  'Test connections and open interactive SSH sessions');

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id FROM sys_role r CROSS JOIN sys_permission p
WHERE r.code = 'ADMIN' AND p.code IN ('credential:view', 'credential:edit', 'ssh:connect');

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id FROM sys_role r CROSS JOIN sys_permission p
WHERE r.code = 'OPS' AND p.code IN ('credential:view', 'ssh:connect');
