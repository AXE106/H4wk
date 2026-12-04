# 数据库设计

数据库：`remote_ops`，字符集 `utf8mb4`，迁移脚本 `backend/src/main/resources/db/migration/V1__init.sql` 至 `V6__alerts_templates.sql、V7__role_assignment_permission.sql`，由 Flyway 管理。

## 表清单

| 表名 | 用途 |
| --- | --- |
| `sys_user` | 用户，密码为 BCrypt 哈希 |
| `sys_role` | 角色（初始 ADMIN / OPS） |
| `sys_permission` | 权限点，如 `host:view` |
| `sys_user_role` | 用户-角色关联 |
| `sys_role_permission` | 角色-权限关联 |
| `host_group` | 主机分组 |
| `managed_host` | 受管主机 |
| `audit_log` | 操作审计日志 |
| `host_credential` | SSH 凭据，密码/私钥为 AES-256-GCM 密文，含首次记录的主机指纹 |
| `ssh_session_record` | SSH 会话记录（活跃/关闭/失败） |
| `host_metric_record` | 主机资源指标历史（V3） |
| `task_execution` | 异步任务执行记录（V4） |

## 说明

- Flyway 配置 `baseline-on-migrate: true`、`clean-disabled: true`，生产环境禁止 clean。
- Hibernate `ddl-auto: validate`，表结构以迁移脚本为准。
- 初始角色与权限由 V1 脚本插入；默认管理员由应用启动时的 `DataInitializer` 按环境变量 `ADMIN_PASSWORD` 创建。
- V2 新增权限 `credential:view`、`credential:edit`、`ssh:connect`；ADMIN 拥有全部，OPS 拥有查看凭据与建立会话权限。
- `host_credential.secret_cipher` 与 `passphrase_cipher` 以 `v1:` 前缀 + Base64(iv||tag||ciphertext) 保存；密钥来自 `CREDENTIAL_ENCRYPTION_KEY`，更换密钥后旧数据不可解密。
- 后续功能表以增量迁移方式追加，历史迁移脚本不做修改。

## V3 迁移（运维功能）

迁移脚本：`backend/src/main/resources/db/migration/V3__operations.sql`

新增表：

| 表名 | 用途 |
| --- | --- |
| `host_metric_record` | 主机资源指标历史（CPU/内存/磁盘/网络/负载），按 `(host_id, collected_at)` 索引 |

新增权限点：`ops:monitor`、`ops:process`、`ops:service`、`file:view`、`file:edit`。
ADMIN 角色获得全部 5 项；OPS 角色获得除 `file:edit` 外的 4 项。

## V4 迁移（异步任务）

迁移脚本：`backend/src/main/resources/db/migration/V4__tasks.sql`

新增表 `task_execution`：

| 字段 | 说明 |
| --- | --- |
| `task_uuid` / `batch_id` | 任务与批次公开标识，UUID 去掉连字符 |
| `module_code` / `module_name` | 执行的运维模块 |
| `host_id` / `host_name` | 目标主机（名称冗余保存，历史不随主机删除） |
| `credential_id` / `params_json` | 凭据与模块参数 |
| `status` | `PENDING` / `RUNNING` / `SUCCESS` / `FAILED` / `CANCELLED` |
| `result_json` / `error_message` | 完整输出（LONGTEXT，上限 200KB）与失败原因 |
| `operator` / `client_ip` | 提交人与来源 IP |
| `started_at` / `finished_at` / `duration_ms` | 执行时间统计 |

索引：`uk_task_uuid`、`idx_task_status`、`idx_task_operator`、`idx_task_created`、`idx_task_batch`、`idx_task_host`。
新增权限 `task:view`、`task:run`、`task:cancel`，ADMIN 与 OPS 均拥有。

## V5 迁移（索引补充）

迁移脚本：`backend/src/main/resources/db/migration/V5__indexes.sql`
新增 `idx_audit_log_operation`（审计按操作类型过滤）与 `idx_session_status_started`（会话历史状态+时间）。

## V6 迁移（告警与模板）

迁移脚本：`backend/src/main/resources/db/migration/V6__alerts_templates.sql`

| 表名 | 用途 |
| --- | --- |
| `alert_rule` | 阈值规则：指标、比较方式、阈值、级别、作用主机、静默窗口、启用状态 |
| `alert_event` | 告警事件：触发/最近发生/确认/恢复时间与操作人；无外键，规则删除后保留历史 |
| `task_template` | 任务模板：模块、JSON 参数、逗号分隔主机 ID、说明与创建人 |

索引与约束：`uk_alert_rule_name`、`uk_task_template_name`；`idx_alert_rule_enabled`、`idx_alert_rule_host`、`idx_alert_event_status_time`、`idx_alert_event_host`、`idx_alert_event_rule`、`idx_alert_event_level`。
新增权限 `alert:view`、`alert:manage`、`template:view`、`template:manage`，ADMIN 与 OPS 均授予。
`alert_event` 冗余保存 `rule_name`、`host_name`，因此规则或主机被删除后历史事件仍可读。

## V7 迁移（角色分配权限）

迁移脚本：`backend/src/main/resources/db/migration/V7__role_assignment_permission.sql`

新增权限 `system:role:edit`，仅授予 ADMIN。查看用户列表（`system:user:view`）和编辑用户基础信息（`system:user:edit`）不再自动意味着可以给用户分配系统角色；创建或更新用户请求中包含 `roleCodes` 时，后端还会单独检查该权限。
