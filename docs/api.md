# API 文档

基础路径：`/api`。除 `POST /api/auth/login` 外，所有接口均需请求头 `Authorization: Bearer <token>`。

统一响应格式：

```json
{ "code": 200, "message": "OK", "data": {} }
```

`code = 200` 为成功；401 表示未认证，403 表示无权限，4xx/5xx 通过 `message` 给出原因。

## 认证

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| POST | `/auth/login` | 公开 | 登录，返回 token 与用户权限 |
| GET | `/auth/me` | 已登录 | 当前用户信息 |
| POST | `/auth/change-password` | 已登录 | 修改密码 |
| POST | `/auth/logout` | 已登录 | 退出（记录审计） |

## 用户与角色

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| GET | `/users` | `system:user:view` | 分页查询用户 |
| GET | `/users/roles` | `system:role:view` | 角色列表 |
| POST | `/users` | `system:user:edit` | 创建用户 |
| PUT | `/users/{id}` | `system:user:edit` | 修改用户 |
| DELETE | `/users/{id}` | `ROLE_ADMIN` | 删除用户（内置 admin 不可删） |

## 主机与分组

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| GET | `/hosts` | `host:view` | 分页查询，参数 `keyword`、`groupId`、`status`（`ONLINE`/`OFFLINE`/`UNKNOWN`）、`page`、`size` |
| POST | `/hosts` | `host:edit` | 创建主机 |
| PUT | `/hosts/{id}` | `host:edit` | 修改主机 |
| DELETE | `/hosts/{id}` | `host:delete` | 删除主机 |
| GET | `/host-groups` | `host:view` | 分组列表（含主机数量） |
| POST | `/host-groups` | `host:edit` | 创建分组 |
| PUT | `/host-groups/{id}` | `host:edit` | 修改分组 |
| DELETE | `/host-groups/{id}` | `host:delete` | 删除分组（组内主机变为未分组） |

## 仪表盘与审计

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| GET | `/dashboard/stats` | 已登录 | 主机/分组/用户/今日操作/活跃会话/活动告警统计；主机按三态返回：`onlineHosts` / `offlineHosts` / `unknownHosts` |
| GET | `/audit-logs` | `audit:view` | 分页查询审计日志 |

## SSH 探测（无状态）

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| POST | `/ssh/probe` | `ssh:connect` | 用临时的地址/端口/用户名/凭据测试 SSH 连通性，不创建主机或凭据、不写数据库 |

请求体：

```json
{
  "hostname": "192.168.1.10",
  "port": 22,
  "username": "root",
  "authType": "PASSWORD",
  "secret": "your-password",
  "passphrase": null
}
```

返回连接结果（成功/失败、耗时、OS 类型、主机指纹）。主机状态（`ONLINE`/`OFFLINE`）由凭据连接测试与指标采集的成功/失败自动回写。

## SSH 凭据

凭据的密码/私钥使用 AES-256-GCM 加密存储，任何接口都不会返回明文。

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| GET | `/hosts/{hostId}/credentials` | `credential:view` | 凭据列表（不含密钥） |
| POST | `/hosts/{hostId}/credentials` | `credential:edit` | 创建凭据（password 或 private key） |
| PUT | `/hosts/{hostId}/credentials/{id}` | `credential:edit` | 修改凭据；`secret` 留空表示保留原值 |
| DELETE | `/hosts/{hostId}/credentials/{id}` | `credential:edit` | 删除凭据 |
| POST | `/hosts/{hostId}/credentials/{id}/test` | `ssh:connect` | SSH 连接测试，返回耗时、系统与主机指纹 |

创建凭据请求体：

```json
{
  "name": "root-password",
  "username": "root",
  "authType": "PASSWORD",
  "secret": "your-password",
  "passphrase": null
}
```

`authType=KEY` 时 `secret` 为 PEM 私钥内容，`passphrase` 为可选的私钥口令。

## SSH 会话

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| GET | `/sessions/active` | `session:view` | 当前活跃会话 |
| GET | `/sessions/history` | `session:view` | 历史会话，参数 `status`、`page`、`size` |
| POST | `/sessions` | `ssh:connect` | 创建会话，参数 `hostId`、`credentialId`、`columns`、`rows` |
| DELETE | `/sessions/{uuid}` | `ssh:connect` | 关闭会话 |

`SessionView` 字段：`uuid`、`hostId`、`hostName`、`hostname`、`platformUser`、`status`、`startedAt`、`lastActiveAt`（最后输入/心跳时间）、`endedAt`、`clientIp`。创建会话的响应会回填 `hostId`，其余主机信息可在随后的活跃会话查询中获取。

## WebSocket 终端

端点：`ws(s)://<host>/ws/terminal/{sessionUuid}?token=<JWT>`

- 握手阶段校验 JWT 与会话归属；无效 token 直接拒绝。
- 客户端消息：`{"type":"input","data":"ls\n"}`, `{"type":"resize","cols":120,"rows":32}`, `{"type":"ping"}`
- 服务端消息：`{"type":"output","data":"..."}`, `{"type":"status","data":"connected|disconnected"}`, `{"type":"error","data":"..."}`, `{"type":"pong"}`
- 空闲超过 `SSH_SESSION_IDLE_TIMEOUT_MS`（默认 30 分钟）的会话由定时任务自动关闭。

## 安全说明

- 主机密钥采用 TOFU（Trust On First Use）：首次连接记录 SHA-256 指纹，后续连接必须匹配，否则拒绝。
- 所有凭据变更、连接测试、会话开关均写入审计日志。

## 资源监控

所有接口通过 SSH 连接真实主机采集数据，不使用模拟数据。

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| GET | `/api/monitor/{hostId}/info` | `ops:monitor` | 主机信息：OS、内核、CPU 型号/核心、内存、运行时间 |
| POST | `/api/monitor/{hostId}/collect` | `ops:monitor` | 采集一次资源快照并落库（CPU/内存/磁盘/网络/负载） |
| GET | `/api/monitor/{hostId}/history?limit=60` | `ops:monitor` | 历史指标，供趋势图使用 |

以上接口均可带可选参数 `credentialId`；不传时自动选用该主机的首个凭据。

## 进程与服务

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| GET | `/api/hosts/{hostId}/processes?keyword=&limit=100` | `ops:process` | 进程列表（PID/用户/CPU/内存/命令） |
| DELETE | `/api/hosts/{hostId}/processes/{pid}?signal=TERM` | `ops:process` | 终止进程（仅允许 TERM/KILL，拒绝 PID 0/1） |
| GET | `/api/hosts/{hostId}/services?all=false` | `ops:service` | systemd 服务列表 |
| POST | `/api/hosts/{hostId}/services/{name}/action?action=restart` | `ops:service` | 服务 start/stop/restart，服务名白名单校验 |

## SFTP 文件管理

路径必须为绝对路径（以 `/` 开头），包含 `..` 会被拒绝（HTTP 400）。

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| GET | `/api/files/{hostId}/list?path=/` | `file:view` | 列目录（名称/类型/大小/权限/所有者/时间） |
| GET | `/api/files/{hostId}/read?path=...` | `file:view` | 读取文本文件（超过 512KB 返回 truncated） |
| GET | `/api/files/{hostId}/download?path=...` | `file:view` | 下载文件（二进制流） |
| POST | `/api/files/{hostId}/upload?path=/dir` | `file:edit` | multipart 上传，字段名 `file` |
| PUT | `/api/files/{hostId}/write?path=...` | `file:edit` | 写入文本内容 |
| POST | `/api/files/{hostId}/mkdir?path=&name=` | `file:edit` | 创建目录 |
| POST | `/api/files/{hostId}/rename?from=&to=` | `file:edit` | 重命名 |
| DELETE | `/api/files/{hostId}?path=...` | `file:edit` | 删除文件/目录 |

## 运维模块中心

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| GET | `/api/modules` | `ops:monitor` | 内置模块列表（编号/名称/描述/系统/风险等级） |
| POST | `/api/modules/{code}/run?hostId=&credentialId=` | `ssh:connect` | 执行模块，body 为参数 map |

内置模块：`HOST_INFO`（主机信息）、`DISK_USAGE`（磁盘使用）、`NETWORK_OVERVIEW`（网络概览）、`LAST_LOGIN`（登录记录）、`PORT_INFO`（端口监听）、`DOCKER_INFO`（Docker 概览）、`SERVICE_STATUS`（服务运行状态）、`SYSTEM_LOG`（系统日志摘要）、`LOG_TAIL`（日志尾部查看，参数 `path`、`lines`）。
所有模块通过 `OperationModule` 接口实现，由 `OperationModuleRegistry` 自动注册，不加载第三方代码。
旧的同步执行端点保留兼容；推荐改用下方任务中心的异步端点。

## 任务中心（异步）

提交后立即返回批次 ID 与任务 ID，SSH 执行在后台有界线程池进行，状态与结果落库。单批次最多 20 台主机。

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| POST | `/tasks/batch` | `task:run` | 提交批量任务；body 见下方示例 |
| GET | `/tasks?status=&moduleCode=&keyword=&page=&size=` | `task:view` | 分页查询任务（支持关键字与状态过滤） |
| GET | `/tasks/{id}` | `task:view` | 任务详情与完整输出 |
| GET | `/tasks/batch/{batchId}/progress` | `task:view` | 批次进度（总数/排队/执行中/成功/失败/取消） |
| POST | `/tasks/{id}/cancel` | `task:cancel` | 取消排队中的任务 |
| DELETE | `/tasks/{id}` | `task:cancel` | 删除终态任务记录 |

提交示例：

```json
{
  "moduleCode": "HOST_INFO",
  "hostIds": [1, 2],
  "credentialId": null,
  "params": {}
}
```

任务状态：`PENDING`（排队）、`RUNNING`（执行中）、`SUCCESS`（成功）、`FAILED`（失败）、`CANCELLED`（已取消）。
`credentialId` 留空时每台主机使用各自的默认凭据；指定时仅建议单主机批次使用。

## 健康探针

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| GET | `/health` | 公开 | 轻量存活探针，返回 `UP` |
| GET | `/api/health/detailed` | `ops:monitor` | 数据库连通性、活跃会话数、任务队列统计 |
| GET | `/` | 公开 | 服务基本信息 |

详细探针只做本地快速检查，不连接远端主机，避免拖慢探针响应。

## 告警中心

告警基于真实采集到的 CPU / 内存 / 磁盘百分比与系统负载评估，不依赖模拟数据。同一规则 + 主机只保留一条活动事件（`FIRING` / `ACKNOWLEDGED`），指标恢复后自动置为 `RESOLVED`。

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| GET | `/api/alerts/summary` | `alert:view` | 活动告警、级别分布、规则数与最近事件 |
| GET | `/api/alerts/rules` | `alert:view` | 规则列表 |
| POST | `/api/alerts/rules` | `alert:manage` | 创建规则 |
| PUT | `/api/alerts/rules/{id}` | `alert:manage` | 修改规则（停用时自动恢复其活动告警） |
| DELETE | `/api/alerts/rules/{id}` | `alert:manage` | 删除规则（活动告警自动恢复，历史保留） |
| GET | `/api/alerts/events?status=&level=&keyword=&page=&size=` | `alert:view` | 分页查询事件 |
| POST | `/api/alerts/events/{id}/ack` | `alert:manage` | 确认触发中的告警 |
| POST | `/api/alerts/events/{id}/resolve` | `alert:manage` | 手动恢复告警 |

规则请求体：

```json
{
  "name": "核心业务 CPU 过高",
  "hostId": null,
  "metric": "CPU",
  "comparator": "GE",
  "threshold": 85,
  "level": "CRITICAL",
  "enabled": true,
  "silenceMinutes": 30,
  "description": "全部主机 CPU 持续高于 85% 时告警"
}
```

- `metric`：`CPU` / `MEMORY` / `DISK` / `LOAD`；`comparator`：`GT` / `GE` / `LT` / `LE`。
- `level`：`INFO` / `WARNING` / `CRITICAL`；`hostId` 为空表示全部主机。
- `silenceMinutes` 为同一规则 + 主机重新触发的静默窗口，`0` 表示不静默。
- 后台默认每 120 秒为配置了规则的主机采集一次指标。可通过 `ALERT_AUTO_COLLECT=false` 关闭，或用 `ALERT_COLLECT_INTERVAL_MS`、`ALERT_MAX_HOSTS_PER_CYCLE` 调整频率与单轮主机数。

## 任务模板

模板保存模块、参数与最多 20 台目标主机，运行时会复用任务中心的批量执行链路（`task:run` 权限），并写入审计。

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| GET | `/api/task-templates` | `template:view` | 模板列表（含主机名称与参数） |
| POST | `/api/task-templates` | `template:manage` | 创建模板 |
| PUT | `/api/task-templates/{id}` | `template:manage` | 修改模板 |
| DELETE | `/api/task-templates/{id}` | `template:manage` | 删除模板 |
| POST | `/api/task-templates/{id}/run` | `task:run` | 按模板下发批量任务，返回 `batchId` 与任务 ID 列表 |

模板请求体与任务提交类似，但不需要 `credentialId`（运行时使用各主机默认凭据）：

```json
{
  "name": "每日磁盘巡检",
  "moduleCode": "DISK_USAGE",
  "hostIds": [1, 2, 3],
  "params": {},
  "description": "工作日早间巡检"
}
```
