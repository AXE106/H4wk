-- ============================================================
-- Phase 5: asynchronous task execution history and permissions
-- ============================================================

CREATE TABLE task_execution (
    id              BIGINT NOT NULL AUTO_INCREMENT,
    task_uuid       VARCHAR(64) NOT NULL COMMENT 'Public task identifier',
    batch_id        VARCHAR(64) DEFAULT NULL COMMENT 'Batch identifier for grouped runs',
    module_code     VARCHAR(64) NOT NULL,
    module_name     VARCHAR(128) DEFAULT NULL,
    host_id         BIGINT NOT NULL,
    host_name       VARCHAR(128) DEFAULT NULL COMMENT 'Denormalized for history retention',
    credential_id   BIGINT DEFAULT NULL,
    params_json     TEXT DEFAULT NULL,
    status          VARCHAR(24) NOT NULL COMMENT 'PENDING/RUNNING/SUCCESS/FAILED/CANCELLED',
    result_json     LONGTEXT DEFAULT NULL,
    error_message   TEXT DEFAULT NULL,
    operator        VARCHAR(64) NOT NULL,
    client_ip       VARCHAR(64) DEFAULT NULL,
    started_at      DATETIME DEFAULT NULL,
    finished_at     DATETIME DEFAULT NULL,
    duration_ms     BIGINT DEFAULT NULL,
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_task_uuid (task_uuid),
    KEY idx_task_status (status),
    KEY idx_task_operator (operator),
    KEY idx_task_created (created_at),
    KEY idx_task_batch (batch_id),
    KEY idx_task_host (host_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Async operation task execution records';

INSERT INTO sys_permission (code, name, description) VALUES
    ('task:view',   'View tasks',   'View task history, status and results'),
    ('task:run',    'Run tasks',    'Submit module runs to single or multiple hosts'),
    ('task:cancel', 'Cancel tasks', 'Cancel queued tasks and remove history');

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id FROM sys_role r CROSS JOIN sys_permission p
WHERE r.code = 'ADMIN' AND p.code IN ('task:view', 'task:run', 'task:cancel');

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id FROM sys_role r CROSS JOIN sys_permission p
WHERE r.code = 'OPS' AND p.code IN ('task:view', 'task:run', 'task:cancel');
