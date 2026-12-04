-- ============================================================
-- Phase 6: alert rules/events, task templates and permissions
-- ============================================================

CREATE TABLE alert_rule (
    id              BIGINT NOT NULL AUTO_INCREMENT,
    name            VARCHAR(128) NOT NULL COMMENT 'Rule name',
    host_id         BIGINT DEFAULT NULL COMMENT 'Target host, NULL means all hosts',
    metric          VARCHAR(16) NOT NULL COMMENT 'CPU / MEMORY / DISK / LOAD',
    comparator      VARCHAR(8) NOT NULL COMMENT 'GT / GE / LT / LE',
    threshold       DOUBLE NOT NULL COMMENT 'Threshold value',
    level           VARCHAR(16) NOT NULL DEFAULT 'WARNING' COMMENT 'INFO / WARNING / CRITICAL',
    enabled         TINYINT(1) NOT NULL DEFAULT 1,
    silence_minutes INT NOT NULL DEFAULT 30 COMMENT 'Suppress re-trigger window',
    description     VARCHAR(255) DEFAULT NULL,
    created_by      VARCHAR(64) DEFAULT NULL,
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_alert_rule_name (name),
    KEY idx_alert_rule_enabled (enabled),
    KEY idx_alert_rule_host (host_id),
    CONSTRAINT fk_alert_rule_host FOREIGN KEY (host_id) REFERENCES managed_host (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Alert rules';

CREATE TABLE alert_event (
    id              BIGINT NOT NULL AUTO_INCREMENT,
    rule_id         BIGINT DEFAULT NULL COMMENT 'No FK: history survives rule deletion',
    rule_name       VARCHAR(128) DEFAULT NULL,
    host_id         BIGINT DEFAULT NULL,
    host_name       VARCHAR(128) DEFAULT NULL,
    metric          VARCHAR(16) NOT NULL,
    comparator      VARCHAR(8) NOT NULL,
    threshold       DOUBLE NOT NULL,
    actual_value    DOUBLE DEFAULT NULL,
    level           VARCHAR(16) NOT NULL,
    message         VARCHAR(512) NOT NULL,
    status          VARCHAR(16) NOT NULL DEFAULT 'FIRING' COMMENT 'FIRING / ACKNOWLEDGED / RESOLVED',
    triggered_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_seen_at    DATETIME DEFAULT NULL,
    acknowledged_at DATETIME DEFAULT NULL,
    acknowledged_by VARCHAR(64) DEFAULT NULL,
    resolved_at     DATETIME DEFAULT NULL,
    resolved_by     VARCHAR(64) DEFAULT NULL,
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_alert_event_status_time (status, triggered_at),
    KEY idx_alert_event_host (host_id),
    KEY idx_alert_event_rule (rule_id),
    KEY idx_alert_event_level (level)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Alert events';

CREATE TABLE task_template (
    id          BIGINT NOT NULL AUTO_INCREMENT,
    name        VARCHAR(128) NOT NULL,
    module_code VARCHAR(64) NOT NULL,
    module_name VARCHAR(128) DEFAULT NULL,
    params_json TEXT DEFAULT NULL,
    host_ids    VARCHAR(1024) NOT NULL COMMENT 'Comma separated host ids',
    description VARCHAR(255) DEFAULT NULL,
    created_by  VARCHAR(64) DEFAULT NULL,
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_task_template_name (name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Reusable batch task templates';

INSERT INTO sys_permission (code, name, description) VALUES
    ('alert:view',     'View alerts',     'View alert rules, active events and statistics'),
    ('alert:manage',   'Manage alerts',   'Create alert rules and acknowledge or resolve events'),
    ('template:view',  'View templates',  'View reusable task templates'),
    ('template:manage','Manage templates','Create, update, delete and run task templates');

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id FROM sys_role r CROSS JOIN sys_permission p
WHERE r.code = 'ADMIN' AND p.code IN ('alert:view', 'alert:manage', 'template:view', 'template:manage');

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id FROM sys_role r CROSS JOIN sys_permission p
WHERE r.code = 'OPS' AND p.code IN ('alert:view', 'alert:manage', 'template:view', 'template:manage');
