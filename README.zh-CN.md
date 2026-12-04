# HAWK OPS

**[English](README.md) | 简体中文**

*基于 SSH 的模块化多主机远程运维控制台：主机资产、Web 终端、资源监控、批量任务与告警，尽在一个工作台。*

## 基本介绍

HAWK OPS 是一个 Web 版远程运维平台，通过真实 SSH 连接管理多台主机。前端为 Vue 3 + Vite + TypeScript，后端为 Spring Boot 4 + JDK 21，数据库使用 MySQL 8.4。

主要功能：主机与分组管理、SSH 凭据加密存储、WebSocket 交互终端、资源监控、进程与服务管理、SFTP 文件管理、多主机批量任务、任务模板、阈值告警与操作审计。登录后进入多区域工作台，支持主机工作区隔离、分屏、收藏与最近访问。

**工作台**

![HAWK OPS 工作台](workbench.png)

**概览（Dashboard）**

![HAWK OPS 概览仪表盘](dashboard.png)

## 环境要求

- JDK 21、Maven 3.9+
- Node.js 20 LTS+
- MySQL 8.4（或使用仓库自带的 Docker Compose）

## 启动步骤

```bash
# 1. 准备配置：复制模板并替换所有 CHANGE_ME 占位符
cp .env.example .env

# 2. 启动数据库（Docker Compose 会自动创建 remote_ops 库）
docker compose -f deploy/docker-compose.yml up -d

# 3. 启动后端：http://localhost:8080
cd backend && mvn spring-boot:run

# 4. 启动前端：http://localhost:5173（/api、/ws 已代理到后端）
cd frontend && npm install && npm run dev
```

若不使用 Docker Compose、自行安装 MySQL 8.4，需**提前建好数据库**（Flyway 只建表、不建库）：

```sql
CREATE DATABASE remote_ops CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
```

首次启动 Flyway 会自动建表并创建管理员 `admin`，密码取自 `.env` 中的 `ADMIN_PASSWORD`。

## 杂项

<details>
<summary>环境变量</summary>

复制 `.env.example` 为 `.env` 并替换所有 `CHANGE_ME`；真实 `.env` 不得提交或上传。

| 变量 | 默认值 | 说明 |
| --- | --- | --- |
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | 本地 MySQL；密码必填 | 数据库连接 |
| `JWT_SECRET` | 必填 | 用 `openssl rand -base64 48` 生成 |
| `JWT_EXPIRATION_MS` | `86400000` | Token 有效期（毫秒） |
| `CREDENTIAL_ENCRYPTION_KEY` | 必填 | AES-256 密钥（Base64，解码后 32 字节） |
| `ADMIN_PASSWORD` | 必填 | 初始管理员密码 |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173,...` | 允许的前端来源 |
| `SSH_CONNECT_TIMEOUT_MS` / `SSH_AUTH_TIMEOUT_MS` | `10000` / `15000` | 连接 / 认证超时 |
| `SSH_SESSION_IDLE_TIMEOUT_MS` | `1800000` | 会话空闲超时 |
| `TASK_CORE_POOL_SIZE` / `TASK_MAX_POOL_SIZE` / `TASK_QUEUE_CAPACITY` | `4` / `8` / `50` | 任务线程池 |
| `ALERT_AUTO_COLLECT` / `ALERT_COLLECT_INTERVAL_MS` | `true` / `120000` | 指标自动采集 |
| `MYSQL_ROOT_PASSWORD` | 必填 | MySQL 容器密码 |

更换 `CREDENTIAL_ENCRYPTION_KEY` 后，已保存的凭据将无法解密，需先迁移旧密文。
</details>

<details>
<summary>打包与部署</summary>

```bash
cd frontend && npm ci && npm run build   # 产物 frontend/dist/
cd backend && mvn clean package          # 产物 backend/target/
```

`frontend/dist/` 可由 Nginx 静态托管，配置见 `deploy/nginx/`。发布包不得包含 `node_modules/`、`frontend/dist/`、`backend/target/`、`.env` 与 `*.local` 文件；`.gitignore` 已按此配置。
</details>

<details>
<summary>目录结构</summary>

```text
remote-ops-console/
├── backend/     # Spring Boot 4 后端：auth / host / credential / ssh / monitor / task / alert / audit
├── frontend/    # Vue 3 前端：views / layouts / components / config / api / stores / i18n
├── deploy/      # MySQL Compose 与 Nginx 配置
├── docs/        # 安装 / 架构 / API / 数据库 / 工作台 / 视觉设计系统
└── .env.example # 配置模板（真实 .env 禁止提交）
```
</details>

<details>
<summary>已知限制</summary>

- Token 黑名单为内存实现，多实例部署需改用 Redis 等共享缓存。
- PTY 尺寸在会话创建时确定，运行期 resize 不发送 SSH window-change 请求。
- 任务取消仅对排队中的任务生效；已执行的远端命令无法中断。
- 任务结果上限 200KB，超出截断；任务历史暂无自动归档。
- 无公开注册接口，用户由管理员创建，符合 RBAC 要求。
</details>

<details>
<summary>文档与安全</summary>

- [安装说明](docs/installation.md) · [架构](docs/architecture.md) · [API](docs/api.md) · [数据库](docs/database.md)
- [工作台设计](docs/HAWK-OPS-WORKBENCH-REDESIGN.md) · [视觉设计系统](docs/VISUAL_DESIGN_SYSTEM.md)
- 生产部署必须替换 `JWT_SECRET`、`DB_PASSWORD`、`ADMIN_PASSWORD`、`CREDENTIAL_ENCRYPTION_KEY`，并通过 HTTPS 访问。如曾误提交 `.env`，请立即轮换全部密钥与密码。
</details>
