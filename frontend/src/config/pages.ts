export type PageKind =
  | 'workbench' | 'dashboard' | 'hosts' | 'groups' | 'credentials' | 'sessions'
  | 'terminal' | 'monitor' | 'process' | 'files' | 'modules'
  | 'tasks' | 'templates' | 'alerts' | 'audit' | 'users'

export type PageScope = 'home' | 'global' | 'host'

export interface PageDefinition {
  path: string
  routeName: string
  title: string
  icon: string
  scope: PageScope
  permission?: string
  requires?: string[]
  /** Include the page in the global command/search surface. */
  command?: boolean
  /** A small set of useful cross-system shortcuts on the dashboard. */
  dashboardShortcut?: boolean
}

/**
 * One registry owns route metadata, scope, labels, icons and permissions.
 * Navigation components should derive their entries from this file rather than
 * maintaining independent arrays of page names and paths.
 */
export const PAGE_DEFINITIONS: Record<PageKind, PageDefinition> = {
  workbench:   { path: '/workbench', routeName: 'Workbench', title: '工作台', icon: 'Grid', scope: 'home', command: true },
  dashboard:   { path: '/dashboard', routeName: 'Dashboard', title: '概览', icon: 'DataBoard', scope: 'global', command: true },

  // Global management: assets and connection resources are managed across hosts.
  hosts:       { path: '/hosts', routeName: 'Hosts', title: '主机资产', icon: 'Monitor', scope: 'global', permission: 'host:view', command: true },
  groups:      { path: '/groups', routeName: 'Groups', title: '主机分组', icon: 'FolderOpened', scope: 'global', permission: 'host:view', command: true },
  credentials: { path: '/credentials', routeName: 'Credentials', title: '凭据库', icon: 'Key', scope: 'global', permission: 'credential:view', requires: ['host:view'], command: true, dashboardShortcut: true },
  sessions:    { path: '/sessions', routeName: 'Sessions', title: 'SSH 会话', icon: 'Link', scope: 'global', permission: 'session:view', command: true },
  tasks:       { path: '/tasks', routeName: 'Tasks', title: '任务中心', icon: 'List', scope: 'global', permission: 'task:view', command: true, dashboardShortcut: true },
  templates:   { path: '/templates', routeName: 'TaskTemplates', title: '任务模板', icon: 'Tickets', scope: 'global', permission: 'template:view', command: true, dashboardShortcut: true },
  alerts:      { path: '/alerts', routeName: 'Alerts', title: '告警中心', icon: 'Bell', scope: 'global', permission: 'alert:view', command: true },
  audit:       { path: '/audit', routeName: 'Audit', title: '审计日志', icon: 'Document', scope: 'global', permission: 'audit:view', command: true },
  users:       { path: '/users', routeName: 'Users', title: '用户管理', icon: 'User', scope: 'global', permission: 'system:user:view', command: true },

  // Host operations: these views always belong to one explicit host workspace.
  terminal:    { path: '/terminal', routeName: 'Terminal', title: '终端', icon: 'Terminal', scope: 'host', permission: 'ssh:connect', command: true },
  monitor:     { path: '/monitor', routeName: 'Monitor', title: '资源监控', icon: 'TrendCharts', scope: 'host', permission: 'ops:monitor', requires: ['host:view', 'credential:view'], command: true },
  process:     { path: '/process', routeName: 'Process', title: '进程与服务', icon: 'Setting', scope: 'host', permission: 'ops:process', requires: ['host:view', 'credential:view'], command: true },
  files:       { path: '/files', routeName: 'Files', title: '文件管理', icon: 'Folder', scope: 'host', permission: 'file:view', requires: ['host:view', 'credential:view'], command: true },
  modules:     { path: '/modules', routeName: 'Modules', title: '运维模块', icon: 'Grid', scope: 'host', permission: 'ops:monitor', requires: ['host:view', 'credential:view'], command: true }
}

export interface GlobalNavigationGroup {
  key: 'overview' | 'assets' | 'operations' | 'system'
  title: string
  pages: PageKind[]
}

/** The global sidebar is the canonical hierarchy for cross-host navigation. */
export const GLOBAL_NAV_GROUPS: GlobalNavigationGroup[] = [
  { key: 'overview', title: '概览', pages: ['dashboard'] },
  { key: 'assets', title: '资产与连接', pages: ['hosts', 'groups', 'credentials', 'sessions'] },
  { key: 'operations', title: '任务与告警', pages: ['tasks', 'templates', 'alerts'] },
  { key: 'system', title: '系统管理', pages: ['audit', 'users'] }
]


export type HostNavigationSurface = 'sidebar' | 'command'
export type HostActionKey = 'terminal' | 'files' | 'monitor' | 'process' | 'service' | 'modules'

export interface HostOperationAction {
  key: HostActionKey
  pageKind: Extract<PageKind, 'terminal' | 'files' | 'monitor' | 'process' | 'modules'>
  title: string
  icon: string
  surfaces: HostNavigationSurface[]
  permission?: string
  subView?: 'process' | 'service'
  /** Optional keyboard shortcut assigned to the primary sidebar action. */
  shortcut?: string
}

/**
 * Canonical single-host operation list. The sidebar is the primary navigation
 * surface; the command palette is the searchable secondary shortcut surface.
 * Object context menus and the WorkArea empty state do not duplicate page links.
 */
export const HOST_OPERATION_ACTIONS: HostOperationAction[] = [
  { key: 'monitor', pageKind: 'monitor', title: '监控', icon: 'TrendCharts', surfaces: ['sidebar', 'command'], shortcut: '1' },
  { key: 'terminal', pageKind: 'terminal', title: '终端', icon: 'Terminal', surfaces: ['sidebar', 'command'], shortcut: '2' },
  { key: 'files', pageKind: 'files', title: '文件', icon: 'Folder', surfaces: ['sidebar', 'command'], shortcut: '3' },
  { key: 'process', pageKind: 'process', title: '进程与服务', icon: 'Cpu', surfaces: ['sidebar', 'command'], subView: 'process', shortcut: '4' },
  { key: 'service', pageKind: 'process', title: '服务', icon: 'Setting', surfaces: ['command'], permission: 'ops:service', subView: 'service' },
  { key: 'modules', pageKind: 'modules', title: '运维模块', icon: 'Grid', surfaces: ['sidebar', 'command'], shortcut: '5' }
]

export interface SpecialCommandAction {
  key: 'quick-connect'
  title: string
  icon: string
}

export const SPECIAL_COMMAND_ACTIONS: SpecialCommandAction[] = [
  { key: 'quick-connect', title: '快速连接主机', icon: 'Plus' }
]

export const HOST_OPERATION_PAGES = (Object.entries(PAGE_DEFINITIONS) as [PageKind, PageDefinition][])
  .filter(([, page]) => page.scope === 'host')
  .map(([kind]) => kind)

export const GLOBAL_MANAGEMENT_PAGES = (Object.entries(PAGE_DEFINITIONS) as [PageKind, PageDefinition][])
  .filter(([, page]) => page.scope === 'global')
  .map(([kind]) => kind)

export const COMMAND_PAGE_KINDS = (Object.entries(PAGE_DEFINITIONS) as [PageKind, PageDefinition][])
  .filter(([, page]) => page.command !== false && page.command === true)
  .map(([kind]) => kind)

export const DASHBOARD_SHORTCUT_PAGES = (Object.entries(PAGE_DEFINITIONS) as [PageKind, PageDefinition][])
  .filter(([, page]) => page.dashboardShortcut)
  .map(([kind]) => kind)

export const PAGE_PERMISSION = Object.fromEntries(
  Object.entries(PAGE_DEFINITIONS).map(([kind, page]) => [
    kind, [...(page.permission ? [page.permission] : []), ...(page.requires || [])]
  ])
) as Record<PageKind, string[]>

export const PAGE_PATH = Object.fromEntries(
  Object.entries(PAGE_DEFINITIONS).map(([kind, page]) => [kind, page.path])
) as Record<PageKind, string>

export const PATH_PAGE = Object.fromEntries(
  Object.entries(PAGE_DEFINITIONS).map(([kind, page]) => [page.path, kind])
) as Record<string, PageKind>

export const PAGE_META = Object.fromEntries(
  Object.entries(PAGE_DEFINITIONS).map(([kind, page]) => [kind, { title: page.title, icon: page.icon, scope: page.scope }])
) as Record<PageKind, { title: string; icon: string; scope: PageScope }>
