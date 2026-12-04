# HAWK OPS 架构与界面设计说明

## 1. 系统分层

```text
Vue 3 / TypeScript
  ├─ View：仪表盘、主机、会话、监控、文件、任务、用户等页面
  ├─ Components / Layout：菜单栏、工具栏、主机树、工作区、任务 Dock
  ├─ Pinia：用户权限、主题、工作区标签、仪表盘数据
  ├─ Router：登录态、页面访问权限、深层链接
  └─ API：Axios 请求封装
          │ HTTP / WebSocket
          ▼
Spring Boot 4
  ├─ Controller：HTTP 接口与参数校验
  ├─ Spring Security：JWT、RBAC、方法级权限
  ├─ Service：业务逻辑、事务、连接生命周期
  ├─ Repository / JPA：数据访问
  ├─ SSH / SFTP：MINA SSHD 连接、终端和文件操作
  ├─ Module Registry：运维模块注册与执行
  └─ Task / Alert / Audit：任务、告警、审计
          │
          ▼
MySQL 8.4 + Flyway
```

前端工作区状态与后端业务数据分开管理：Pinia 保存当前目标、打开的标签和布局状态；工作区布局元数据在本地浏览器持久化，终端标签和活动会话不恢复；主机、凭据、会话记录、任务和审计数据仍以服务端为准。

## 2. 前端核心结构

- `src/config/pages.ts`：页面 path、route name、标题、图标和权限要求的统一定义。
- `src/router/index.ts`：登录态、深层 URL 和页面权限守卫。
- `src/layouts/ConsoleLayout.vue`：应用外壳与区域排布。
- `src/components/AppMenuBar.vue`：顶层菜单、用户入口和主题切换。
- `src/components/QuickToolBar.vue`：依据当前目标和权限显示快捷操作。
- `src/components/HostTreePanel.vue`：主机分组、搜索、目标选择和上下文操作。
- `src/components/WorkArea.vue`：分层工作区标签、主机子标签和可选分屏；首次访问时才挂载页面，已访问的页面在工作区切换时保留实例。
- `src/components/TaskDockPanel.vue`：可折叠的任务与事件区域。
- `src/stores/workbench.ts`：Home / Console / 主机工作区状态、目标主机、收藏/最近主机、分屏布局和筛选状态。

页面权限由 `pages.ts` 统一声明。`permission` 与 `requires` 中的权限必须全部满足；菜单、工作区入口和路由守卫使用同一份定义。前端权限只负责界面体验，服务端 `@PreAuthorize` 仍是最终访问控制。

## 3. 后端业务边界

后端按业务职责拆分为 `auth`、`permission`、`user`、`host`、`credential`、`ssh`、`session`、`terminal`、`monitor`、`process`、`service`、`file`、`module`、`task`、`alert`、`audit` 和 `common` 等模块。

一般请求路径为：Controller 校验参数和权限 → Service 执行业务逻辑及事务 → Repository 访问数据库。SSH 建连和终端生命周期由 SSH / Session / Terminal 模块协作；SFTP 文件操作由文件模块调用 SSH 能力；可扩展运维任务通过模块注册机制执行。

Flyway 迁移从 V1 到 V7。新增的 V7 单独引入 `system:role:edit`，将“查看用户 / 编辑用户资料”和“给用户分配系统角色”分开授权。

## 4. 工作台设计原则

本项目借鉴专业桌面控制台的操作理念：

- 顶部菜单负责低频、全局操作；快捷工具栏负责当前目标相关的高频操作。
- 左侧主机树负责定位和选择目标，不重复承担完整主机管理表格的职责。
- 中央区域采用两级标签：一级切换主机工作区，二级切换该主机的终端、监控、文件、进程等功能。不同主机的子标签相互独立。
- 底部任务 Dock 默认折叠，展开后可切换任务/事件并调整高度。
- 主机树宽度可调整；状态、按钮、权限和空状态使用统一的设计令牌。
- 减少常驻说明文字；把操作含义放在明确的菜单、按钮和必要的 Tooltip 中。

该结构参考 Adaptix 的 Dock / Tab 工作区、任务面板和上下文菜单思路，但不复制其产品功能或具体界面。

## 5. 状态和数据约定

主机状态采用三态：

- `ONLINE`：最近一次由服务端完成的 SSH 凭据连接测试成功。
- `OFFLINE`：最近一次服务端 SSH 连接测试失败。
- `UNKNOWN`：尚无服务端连接测试结果。

新建表单中的预检用于提前反馈连接问题，并可将成功预检获得的指纹随凭据保存；主机持久化后，仍通过服务端凭据测试确认状态。状态图表与列表读取服务端统计，不使用固定演示值。

## 6. 后续需要持续关注的事项

1. `WorkArea.vue` 用 `v-show` 保留已打开面板实例，以维持终端状态。带轮询的隐藏页面可能继续运行，后续可为页面统一增加 active/inactive 生命周期协议。
2. 当前终端 WebSocket 握手仍从查询参数接收 JWT。查询参数可能进入代理访问日志；更稳妥的方案是短时一次性 WebSocket ticket 或受控的握手 Cookie。
3. SSH 首次信任仍属于 TOFU。首次连接前应通过独立渠道核验指纹；不能把“首次观察到的指纹”理解为已经完成带外身份验证。
4. 本轮未执行数据库迁移、真实 SSH / SFTP 测试或完整构建，必须在用户实际开发环境中完成回归。

## 7. 完整工作台设计规范

工作区页面层级、菜单职责、导航行为、视觉令牌、持久化策略和回归清单见 [`HAWK-OPS-WORKBENCH-REDESIGN.md`](HAWK-OPS-WORKBENCH-REDESIGN.md)。
