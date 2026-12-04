<<<<<<< HEAD
# HAWK OPS — 模块化多主机远程运维控制台

基于 SSH 协议的 Web 远程运维管理平台（界面为中文，技术栈：Spring Boot 4 + MySQL 8.4 / Vue 3 + Vite + TypeScript）。

> 本项目仅用于经过授权的远程主机运维管理，不实现隐蔽控制、恶意载荷或持久化控制等攻击性功能。

## 功能总览

| 功能域 | 说明 |
| --- | --- |
| 用户登录与权限 | JWT 认证、BCrypt、RBAC 角色权限、`@PreAuthorize` 方法级鉴权、登出 Token 即时失效 |
| 主机管理与分组 | 主机/分组 CRUD、分页搜索、按在线状态筛选 |
| SSH 凭据管理 | AES-256-GCM 加密存储，密码/私钥不回传，连接测试与 TOFU 指纹记录 |
| SSH 连接与会话 | Apache MINA SSHD 真实连接、会话创建/关闭、空闲自动清理 |
| WebSocket 交互终端 | xterm.js 前端、JWT 握手鉴权、实时输入输出、会话归属校验 |
| 资源监控 | CPU/内存/磁盘/网络/负载真实采集、ECharts 趋势图、历史落库、主机状态探活回写 |
| 进程与服务管理 | 进程查询与受控终止、systemd 服务查询/启停/重启 |
| SFTP 文件管理 | 目录浏览、上传/下载、读写、重命名、删除，路径穿越防护 |
| 运维模块中心 | `OperationModule` + 注册机制，内置只读模块（主机信息、磁盘、网络、端口、Docker、服务、日志等） |
| 异步任务中心 | 多主机批量任务、有界线程池异步执行、历史落库、状态过滤与结果查看 |
| 任务模板 | 模块 + 参数 + 主机组合保存、一键复用下发 |
| 告警中心 | 阈值规则、真实指标评估、事件确认/恢复、顶部通知徽标 |
| 操作审计 | 登录/登出/凭据/会话/任务等关键操作全量落库，分页检索 |

## 界面布局（工作台模式）

- **多区域工作台**：登录后默认进入工作台起始页；顶部菜单栏 + 上下文快捷工具栏 + 左侧主机导航 + 中央分层标签工作区 + 底部任务与事件 Dock。主题跟随操作系统外观设置，提供一致的浅色与深色主题。
- **左侧主机导航**：分组、收藏与最近主机；支持展开/折叠、名称/IP 搜索、在线状态筛选，单击选择目标、双击打开独立主机工作区、右键快捷操作。
- **单表单添加主机**：全部字段同一窗口填写；测试连接走无状态探测端点 `POST /api/ssh/probe`，不写数据库，避免脏数据。
- **中央工作区**：一级标签切换 Home / Console / 各主机工作区；二级标签组织终端、监控、文件、进程等功能。支持标签排序、独立关闭、左右/上下分屏与分隔条拖动；不同主机保留各自的工作状态。
- **底部任务 Dock**：任务与告警事件的时间/目标/状态/错误信息，默认折叠，可展开、调整高度、过滤并定时刷新。
- **权限渲染**：菜单、快捷工具栏、工作区标签统一从 `frontend/src/config/pages.ts` 的权限表派生，与后端 `@PreAuthorize` 一致；越权访问导向 403。 用户角色分配另需 `system:role:edit`，由 Flyway V7 为 ADMIN 授权。

## 工作台设计说明

完整的工作区层级与交互方式见 [`docs/HAWK-OPS-WORKBENCH-REDESIGN.md`](docs/HAWK-OPS-WORKBENCH-REDESIGN.md)；视觉设计原则、颜色、字体、间距、控件尺寸、组件规范与可访问性要求见 [`docs/VISUAL_DESIGN_SYSTEM.md`](docs/VISUAL_DESIGN_SYSTEM.md)。

## 配置

复制 `.env.example` 为 `.env`，必须替换所有 `CHANGE_ME`。真实 `.env` 不得上传、提交或放入发布包。关键变量：

| 环境变量 | 默认值 | 说明 |
| --- | --- | --- |
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | 本地 MySQL；密码必须自行设置 | 数据库连接 |
| `JWT_SECRET` | 必须自行设置 | 使用 `openssl rand -base64 48` 生成 |
| `JWT_EXPIRATION_MS` | `86400000` | token 有效期（毫秒） |
| `CREDENTIAL_ENCRYPTION_KEY` | 必须自行设置 | AES-256 密钥（Base64，解码后恰好 32 字节） |
| `ADMIN_PASSWORD` | 必须自行设置 | 首次启动创建的 admin 初始密码 |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:5173,...` | 允许的前端来源 |
| `SSH_CONNECT_TIMEOUT_MS` | `10000` | TCP 连接超时 |
| `SSH_AUTH_TIMEOUT_MS` | `15000` | SSH 认证超时 |
| `SSH_SESSION_IDLE_TIMEOUT_MS` | `1800000` | 会话空闲超时（30 分钟） |
| `TASK_CORE_POOL_SIZE` / `TASK_MAX_POOL_SIZE` / `TASK_QUEUE_CAPACITY` | `4` / `8` / `50` | 任务线程池 |
| `ALERT_AUTO_COLLECT` | `true` | 是否为配置了规则的主机自动采集指标 |
| `ALERT_COLLECT_INTERVAL_MS` | `120000` | 自动采集间隔 |
| `ALERT_MAX_HOSTS_PER_CYCLE` | `10` | 单轮最多采集主机数 |
| `ALERT_INITIAL_DELAY_MS` | `60000` | 启动后首次采集延迟 |
| `MYSQL_ROOT_PASSWORD` | 必须自行设置 | MySQL 容器密码（docker compose 用） |

> ⚠️ 更换 `CREDENTIAL_ENCRYPTION_KEY` 后，已保存的凭据将无法解密，需重新录入。

## 目录结构

```
remote-ops-console/
├── backend/                 # Spring Boot 4 后端（JDK 21）
│   ├── pom.xml
│   └── src/main/
│       ├── java/com/example/remoteops/
│       │   ├── common/      # 统一响应 / 异常 / 仪表盘 / 健康探针
│       │   ├── config/      # Security / WebSocket / 初始化
│       │   ├── auth/        # JWT 认证 + Token 黑名单
│       │   ├── user/ permission/
│       │   ├── host/        # 主机与分组
│       │   ├── credential/ ssh/ session/ terminal/   # SSH 核心
│       │   ├── monitor/ process/ service/ file/ module/
│       │   ├── task/        # 异步任务引擎 + 任务模板
│       │   ├── alert/       # 告警规则、事件与自动采集
│       │   └── audit/       # 操作审计
│       └── resources/
│           ├── application.yml
│           └── db/migration/V1~V7__*.sql
├── frontend/                # Vue 3 前端
│   ├── src/views/           # 登录 / 仪表盘 / 主机 / 分组 / 凭据 / 会话 / 终端 / 监控 / 进程 / 文件 / 模块 / 任务 / 模板 / 告警 / 审计 / 用户 / 403/404
│   ├── src/layouts/         # 多区域工作台布局
│   ├── src/components/      # AppMenuBar / QuickToolBar / HostTreePanel / WorkArea / TaskDockPanel / HostFormDialog 等共享组件
│   ├── src/composables/     # useEChart：主题感知 + 尺寸自适应
│   ├── src/styles/          # tokens.css（设计令牌）/ index.css（全局样式）
│   ├── src/config/          # pages.ts：路由、页面标题、图标、权限单一来源
│   ├── src/api/ stores/ router/ utils/ types/
│   └── package.json
├── deploy/                  # MySQL Compose 与 Nginx 配置
├── docs/                    # API / 数据库 / 安装 / 工作台 / 视觉设计系统
└── .env.example
```

> 安全提示：不要把 `.env` 放入源码包。若你已有保存的 SSH 凭据，必须继续使用原来的 `CREDENTIAL_ENCRYPTION_KEY`；更换密钥前先完成旧密文迁移。

## 环境要求

- JDK 21、Maven 3.9+
- Node.js 20 LTS+
- MySQL 8.4（或使用 Docker Compose）
- 现代浏览器

## 启动步骤

### 1. 启动数据库

```bash
cp .env.example .env        # 按需修改密码与密钥
docker compose -f deploy/docker-compose.yml up -d
```

无 Docker 时可自行安装 MySQL 8.4，并创建数据库 `remote_ops`（utf8mb4）。

### 2. 启动后端

```bash
cd backend
mvn spring-boot:run
```

首次启动 Flyway 会自动建表并创建默认管理员 `admin`，初始密码取你设置的 `ADMIN_PASSWORD`。

后端地址：`http://localhost:8080`

### 3. 启动前端

```bash
cd frontend
npm install
npm run dev
```

前端地址：`http://localhost:5173`，Vite 已将 `/api` 代理到后端。

## 打包与部署

### 开发模式

```bash
cd frontend
npm install            # 首次安装；CI 中建议使用 npm ci
npm run dev            # http://localhost:5173，/api 与 /ws 代理到 localhost:8080
npm run typecheck      # 仅执行 vue-tsc --noEmit
```

### 生产构建

```bash
cd frontend
npm ci                 # 按 package-lock.json 精确安装
npm run build          # vue-tsc --noEmit && vite build
```

产物在 `frontend/dist/`，可直接由 Nginx 静态托管（配置见 `deploy/nginx/`）。后端打包：

```bash
cd backend && mvn clean package
java -jar target/*.jar
```

### 发布包规范

- **不得包含** `node_modules/`、`frontend/dist/`（dist 由目标机执行 `npm run build` 生成）、`backend/target/`、`.env` 与任何 `*.local` 文件。
- **必须包含** `package.json`、`package-lock.json`、前端源代码、后端源代码、`deploy/`、`docs/`、`.env.example`。
- 根目录 `.gitignore` 已按上述规则配置。
- `.env` 中的 `JWT_SECRET`、`DB_PASSWORD`、`ADMIN_PASSWORD`、`CREDENTIAL_ENCRYPTION_KEY` 等敏感值只允许在部署环境设置，禁止提交。

## 已知限制

- `TokenBlacklist` 为内存实现，单实例部署即时生效；多实例部署需替换为 Redis 等共享缓存。
- PTY 尺寸在会话创建时确定，运行期 resize 仅记录到服务端，不发送 SSH window-change 请求（Apache MINA SSHD 2.x 未公开该 API）。
- 任务取消仅对排队中（`PENDING`）任务生效；已进入 SSH 执行的任务无法中断远端命令。
- 任务执行结果上限 200KB，超出部分截断；任务历史目前无自动归档清理。
- 公开注册接口未提供，用户由管理员在「用户管理」中创建，符合 RBAC 安全要求。
- 生产部署必须替换 `JWT_SECRET`、`DB_PASSWORD`、`ADMIN_PASSWORD`、`CREDENTIAL_ENCRYPTION_KEY`，并通过 HTTPS 访问。
=======
# H4wk
HAWK OPS: A remote O&amp;M platform integrating host management, web terminal, and batch tasks by ssh.
>>>>>>> 8e96b3845a6777e4017b24a8fdd81c9d670dafac
