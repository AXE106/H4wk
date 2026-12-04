# HAWK OPS 第二轮优化与架构说明

## 一、交付说明

本轮基于用户提供的 `hawk.zip` 直接修改源代码，没有重新创建项目，也没有替换技术栈。

交付内容：

- `HAWK_OPS_优化版.zip`：优化后的完整源代码。
- 项目内 `docs/architecture.md`：架构分层、工作台设计原则和后续风险说明。

本轮目标是让已有项目更容易维护、页面结构更统一、权限控制更一致，并修复发现的实际逻辑缺陷。没有把“编译通过”或“静态检查通过”冒充为完整运行测试。

## 二、整体架构分析

### 2.1 技术栈与分层

**前端**：Vue 3、TypeScript、Vite、Pinia、Vue Router、Element Plus、Axios、ECharts、xterm.js。

**后端**：Spring Boot 4、Spring Security 7、Spring Data JPA、MySQL 8.4、Flyway、JWT、Apache MINA SSHD、WebSocket、SFTP。

**前端主要分层**：

- 页面层：`views/`，承载仪表盘、主机、会话、监控、文件、任务、告警、审计和用户功能。
- 组件层：`components/`，承载菜单栏、快捷工具栏、主机树、工作区、任务 Dock 和表单。
- 布局层：`layouts/`，负责应用整体区域排布。
- 状态层：`stores/`，分别管理用户、主题、工作区和仪表盘数据。
- 路由层：`router/`，负责导航与前端访问控制。
- API 层：`api/`，集中封装前后端请求。

**后端主要业务模块**：`auth`、`permission`、`user`、`host`、`credential`、`ssh`、`session`、`terminal`、`monitor`、`process`、`service`、`file`、`module`、`task`、`alert`、`audit` 和 `common`。

一般业务请求遵循 Controller → Service → Repository → MySQL 的分层。SSH、终端和 SFTP 由专门模块协作；任务通过模块注册机制执行；Flyway 管理数据库增量迁移。

### 2.2 架构判断

项目已经有清晰的业务模块边界，Spring Boot + Vue 的组合也适合当前体量。当前主要问题不是技术栈选错，而是：

1. 页面、菜单和工作区存在重复的页面元数据与权限判断。
2. 页面导航状态和工作区标签状态容易脱节。
3. 前端按钮可见性与服务端权限边界没有完全对应。
4. 某些统计状态的写入时机与用户看到的结果不一致。
5. 部分页面保留了重复入口和过量的说明性文案。

因此，本轮以统一元数据、统一权限判断、缩减重复组件和清理冗余文件为主，而不是大规模改写后端架构。

## 三、本轮完成的修改

### 3.1 工作台结构与视觉

主要修改：

- `frontend/src/layouts/ConsoleLayout.vue`
- `frontend/src/components/AppMenuBar.vue`
- `frontend/src/components/QuickToolBar.vue`
- `frontend/src/components/HostTreePanel.vue`
- `frontend/src/components/WorkArea.vue`
- `frontend/src/components/TaskDockPanel.vue`
- `frontend/src/styles/tokens.css`
- `frontend/src/styles/index.css`

布局收敛为：

1. 顶部菜单：全局导航、视图、工具、设置和用户入口。
2. 第二层快捷工具栏：只展示当前权限允许、且与当前目标相关的常用操作。
3. 左侧主机树：分组、搜索、目标选择、右键上下文菜单；宽度可拖动调整。
4. 中央多标签工作区：打开终端、监控、文件等功能时按需创建标签，切换时保留必要运行状态。
5. 底部任务 Dock：默认折叠，避免常驻占用中央工作区域。

视觉上统一了石墨灰深色主题、低饱和蓝色强调色、边框、间距、控件高度和圆角令牌；亮色主题继续保留。设计参考 Adaptix 的 Dock / Tab 工作区、任务面板、右键菜单和双击操作思路，但没有复制其具体布局和产品功能。

### 3.2 页面元数据与权限映射统一

新增：

- `frontend/src/config/pages.ts`

删除：

- `frontend/src/config/permissions.ts`

`pages.ts` 统一维护页面路径、路由名称、标题、图标和权限要求。部分页面需要多个权限同时满足，例如监控、进程、文件和模块页面。

同时调整：

- `frontend/src/router/index.ts`
- `frontend/src/stores/workbench.ts`
- 菜单、工具栏、主机树和仪表盘等页面入口。

修复了页面路由名称与权限字典键不一致导致的权限查表问题。现在直接输入深层 URL 时，路由守卫会先确保用户资料已加载，再按页面类型检查全部必需权限；工作区打开页面时也进行相同校验。

需要强调：前端守卫不是安全边界。服务端接口的 `@PreAuthorize` 仍然必须保留并独立执行。

### 3.3 角色分配权限独立化

新增数据库迁移：

- `backend/src/main/resources/db/migration/V7__role_assignment_permission.sql`

新增权限 `system:role:edit`，只授予 ADMIN。

修改：

- `backend/src/main/java/com/example/remoteops/user/UserController.java`
- `frontend/src/views/system/UserListView.vue`

现在“查看用户”“编辑用户资料”和“为用户分配系统角色”不再被视为同一种权限。前端只有在具备角色分配权限时才加载角色列表、显示角色编辑控件；后端在请求包含 `roleCodes` 时额外检查 `system:role:edit`。

已有数据库在启动时会由 Flyway 执行 V7。升级前请先备份数据库。

### 3.4 主机与凭据表单、状态链路

修改：

- `frontend/src/components/HostFormDialog.vue`
- `frontend/src/api/host.ts`
- `backend/src/main/java/com/example/remoteops/host/HostController.java`
- `backend/src/main/java/com/example/remoteops/host/HostService.java`
- `backend/src/main/java/com/example/remoteops/host/dto/HostDtos.java`
- `backend/src/main/java/com/example/remoteops/credential/CredentialService.java`
- `backend/src/main/java/com/example/remoteops/credential/dto/CredentialDtos.java`

添加主机仍在同一窗口填写主机信息和 SSH 凭据。新增 `POST /api/hosts/with-credential`，主机和首个凭据在同一个数据库事务中保存，防止凭据加密或写库失败后留下只有主机、没有凭据的记录。

SSH 连接预检不写入数据库；成功时可把返回指纹用于首次凭据固定。创建完成后，再通过已保存的凭据执行服务端连接测试，依据实际服务端结果更新主机状态。若测试失败，主机仍然保留，但界面会明确提示连接失败，不会把保存失败和连接失败混为一谈。

主机状态定义为：

- `ONLINE`：最近一次服务端 SSH 凭据测试成功。
- `OFFLINE`：最近一次服务端 SSH 测试失败。
- `UNKNOWN`：尚无服务端测试结果。

测试结果更新后会刷新主机树和仪表盘统计；成功预检返回的操作系统类型会用于新主机信息。

### 3.5 仪表盘数据与权限

修改：

- `backend/src/main/java/com/example/remoteops/common/DashboardController.java`
- `frontend/src/views/dashboard/DashboardView.vue`

仪表盘统计按用户权限返回数据：没有主机查看权限时，不返回主机统计聚合；用户数、审计数、会话数和告警数也分别按对应权限控制。图表增加加载失败、空数据和重试状态；主机状态图点击后会带状态筛选打开主机列表。

这避免了只隐藏页面入口，却仍通过仪表盘统计接口暴露其他模块聚合信息的情况。

### 3.6 更多页面的权限与交互

修改以下页面，统一控制入口、按钮和数据加载：

- `AlertCenterView.vue`
- `CredentialView.vue`
- `FileManagerView.vue`
- `GroupListView.vue`
- `HostListView.vue`
- `ModuleCenterView.vue`
- `ProcessView.vue`
- `SessionTablePanel.vue`
- `TaskCenterView.vue`
- `TaskTemplateView.vue`
- `UserListView.vue`

重点是：没有权限的用户不显示不可执行的按钮；读取与修改权限分开；模块页面入口与对应权限组合一致；右键菜单只显示当前角色能执行的操作；创建会话的入口要求相应主机、凭据和连接权限。

### 3.7 安全配置与敏感文件

修改：

- `backend/src/main/java/com/example/remoteops/config/WebSocketConfig.java`
- `backend/src/main/resources/application.yml`
- `deploy/docker-compose.yml`
- `.env.example`
- `.gitignore`
- `docs/installation.md`

WebSocket Origin 从通配符改为读取 `CORS_ALLOWED_ORIGINS` 配置。数据库密码、JWT 密钥、凭据加密密钥和管理员初始密码不再使用弱默认值，必须通过环境配置提供。`.gitignore` 补充排除依赖目录、构建产物、日志、IDE 文件和敏感环境配置。

本次交付 ZIP 不包含原压缩包中的 `.env`，只保留 `.env.example`。

### 3.8 删除确认无用的代码

- 删除未被当前工作区注册和引用的旧版 `SessionListView.vue`。
- 删除旧权限映射文件 `permissions.ts`，权限元数据统一到 `pages.ts`。

没有进行大范围“猜测式删除”。未能证明未使用的组件和模块均予以保留，避免清理时破坏已有业务功能。

## 四、修改涉及范围

本轮修改涉及约 40 个源代码、配置和文档路径，并新增 V7 数据库迁移与架构文档。主要集中于前端工作台、路由权限、主机表单、仪表盘、用户角色权限和安全配置。

未改变项目的核心技术栈，也没有删除 SSH、SFTP、WebSocket 终端、监控、任务、告警和审计等既有模块。

## 五、验证结果与边界

已执行的静态检查：

- TypeScript / Vue Script 语法扫描：53 个文件，0 个语法诊断。
- `package.json`、`package-lock.json`：JSON 解析通过。
- `backend/pom.xml`：XML 解析通过。
- `application.yml`、Docker Compose：YAML 解析通过。
- 已检查旧权限文件引用：0 处。
- 已检查旧 SessionListView 引用：0 处。
- 交付工作树中未包含 `.env`、`node_modules` 和 `target`。

尚未完成的验证：

- 当前执行环境没有 Maven，因此没有执行 `mvn clean compile` 或后端测试。
- 前端依赖安装曾因网络等待超时，本轮没有 `node_modules`，因此没有执行 `vue-tsc` 完整类型检查和 Vite 生产构建。
- 没有连接用户的 MySQL 数据库，所以没有实际执行 Flyway V7。
- 没有访问用户的真实 SSH 主机，因此未验证连接、终端、SFTP 和监控回归。

所以目前能确认的是静态语法和配置文件检查通过，不能声称项目已通过完整构建或运行测试。

## 六、仍需关注的技术风险

1. **WebSocket Token 传递方式**：当前终端握手仍通过 URL 查询参数接收 JWT，可能进入代理访问日志。建议后续改为短时一次性 WebSocket ticket 或受控 Cookie。
2. **SSH 首次信任**：当前仍是 TOFU 模式。第一次连接前应通过独立渠道核验服务器指纹；第一次自动观察到指纹并不等于带外身份验证。
3. **隐藏标签仍保持挂载**：工作区使用 `v-show` 保留终端等状态；有定时轮询的隐藏页面可能继续运行。后续可以增加统一的面板 active/inactive 生命周期机制。
4. **多角色组合测试**：当前按页面要求的权限集合实施前端门禁，但仍应以 ADMIN、OPS 和自定义角色进行接口级回归，重点测试直接 URL、直接 API、Token 失效和权限变更。
5. **敏感配置**：原始 ZIP 包含 `.env`。交付 ZIP 已移除该文件。请把原有配置视为可能暴露：轮换数据库密码、JWT 密钥和管理员密码；但不要直接替换 `CREDENTIAL_ENCRYPTION_KEY`，否则原数据库中已保存的 SSH 凭据可能无法解密。必须先用旧密钥解密并重新加密，完成迁移后再轮换。

## 七、建议的本地验收顺序

1. 备份当前项目目录和 MySQL 数据库。
2. 解压优化版源代码；不要把 ZIP 当成增量覆盖包。
3. 通过环境变量或本地配置提供数据库、JWT、AES 和管理员配置；保留原 AES 解密密钥，直到完成独立密钥迁移。
4. 确认连接原数据库后启动后端，让 Flyway 检查并执行 V7。
5. 在 `frontend` 目录执行 `npm ci`，再执行 `npm run typecheck` 和 `npm run build`。
6. 分别用 ADMIN、OPS 和自定义角色测试菜单、直接 URL、直接 API。
7. 添加主机，分别验证密码认证、私钥认证、预检成功、预检失败、保存凭据和不保存凭据。
8. 验证主机状态统计、监控、终端、SFTP、任务和审计功能。

建议先在备份或测试数据库上验收，不要直接把未验证的版本覆盖到唯一正在使用的项目目录。
