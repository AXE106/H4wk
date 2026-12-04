-- ============================================================
-- Phase 3: Operations modules, resource metrics and permissions
-- ============================================================

CREATE TABLE host_metric_record (
    id              BIGINT NOT NULL AUTO_INCREMENT,
    host_id         BIGINT NOT NULL,
    cpu_usage       DOUBLE DEFAULT NULL COMMENT 'CPU usage percent',
    mem_total       BIGINT DEFAULT NULL COMMENT 'Total memory in bytes',
    mem_used        BIGINT DEFAULT NULL COMMENT 'Used memory in bytes',
    mem_usage       DOUBLE DEFAULT NULL COMMENT 'Memory usage percent',
    disk_total      BIGINT DEFAULT NULL COMMENT 'Total disk in bytes',
    disk_used       BIGINT DEFAULT NULL COMMENT 'Used disk in bytes',
    disk_usage      DOUBLE DEFAULT NULL COMMENT 'Disk usage percent',
    load_avg        VARCHAR(64) DEFAULT NULL COMMENT 'Load average 1/5/15 min',
    net_rx_bytes    BIGINT DEFAULT NULL COMMENT 'Cumulative received bytes',
    net_tx_bytes    BIGINT DEFAULT NULL COMMENT 'Cumulative transmitted bytes',
    collected_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_metric_host_time (host_id, collected_at),
    CONSTRAINT fk_metric_host FOREIGN KEY (host_id) REFERENCES managed_host (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='Historical host resource metrics';

INSERT INTO sys_permission (code, name, description) VALUES
    ('ops:monitor',  'View monitoring',   'Collect host info, CPU, memory, disk and network metrics'),
    ('ops:process',  'View/control processes', 'List processes and stop a selected process'),
    ('ops:service',  'Manage services',   'Query, start, stop and restart system services'),
    ('file:view',    'Browse files',      'Browse remote directories via SFTP'),
    ('file:edit',    'Manage files',      'Upload, download, rename and delete remote files');

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id FROM sys_role r CROSS JOIN sys_permission p
WHERE r.code = 'ADMIN' AND p.code IN ('ops:monitor', 'ops:process', 'ops:service', 'file:view', 'file:edit');

INSERT INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id FROM sys_role r CROSS JOIN sys_permission p
WHERE r.code = 'OPS' AND p.code IN ('ops:monitor', 'ops:process', 'ops:service', 'file:view');
