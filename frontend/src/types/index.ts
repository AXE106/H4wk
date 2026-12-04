export interface ApiResponse<T> {
  code: number
  message: string
  data: T
}

export interface PageResponse<T> {
  content: T[]
  total: number
  page: number
  size: number
}

export interface LoginRequest {
  username: string
  password: string
}

export interface UserInfo {
  id: number
  username: string
  nickname: string | null
  email: string | null
  roles: string[]
  permissions: string[]
}

export interface LoginResponse {
  token: string
  tokenType: string
  expiresIn: number
  user: UserInfo
}

export interface UserView {
  id: number
  username: string
  nickname: string | null
  email: string | null
  enabled: boolean
  roles: string[]
  createdAt: string
}

export interface RoleView {
  id: number
  code: string
  name: string
  description: string | null
}

export interface CreateUserRequest {
  username: string
  password: string
  nickname?: string
  email?: string
  enabled?: boolean
  roleCodes?: string[]
}

export interface UpdateUserRequest {
  nickname?: string
  email?: string
  enabled?: boolean
  roleCodes?: string[]
  password?: string
}

export interface GroupView {
  id: number
  name: string
  description: string | null
  color: string
  hostCount: number
}

export interface HostView {
  id: number
  name: string
  hostname: string
  port: number
  username: string | null
  authType: string
  osType: string | null
  description: string | null
  status: string
  tags: string | null
  groupId: number | null
  groupName: string | null
}

export interface CreateHostRequest {
  name: string
  hostname: string
  port?: number
  username?: string
  authType?: string
  osType?: string
  description?: string
  tags?: string
  groupId?: number | null
}

export interface UpdateHostRequest extends CreateHostRequest {
  status?: string
}

export interface AuditLogView {
  id: number
  username: string | null
  operation: string
  resource: string | null
  detail: string | null
  clientIp: string | null
  createdAt: string
}

export interface DashboardStats {
  totalHosts: number
  onlineHosts: number
  totalGroups: number
  totalUsers: number
  auditToday: number
  activeSessions: number
  activeAlerts: number
  offlineHosts?: number
  unknownHosts?: number
}

// Phase 2: SSH credentials, sessions and terminal
export interface CredentialView {
  id: number
  hostId: number
  hostName: string
  name: string
  username: string
  authType: 'PASSWORD' | 'KEY'
  hasPassphrase: boolean
  verified: boolean
  createdAt: string
}

export interface CreateCredentialRequest {
  name: string
  username: string
  secret: string
  passphrase?: string
  authType: 'PASSWORD' | 'KEY'
  hostFingerprint?: string
}

export interface UpdateCredentialRequest {
  name: string
  username: string
  secret?: string
  passphrase?: string
  authType: 'PASSWORD' | 'KEY'
}

export interface ConnectionTestResult {
  success: boolean
  elapsedMs: number
  osType: string | null
  detail: string | null
  fingerprint: string | null
}

export interface SessionView {
  uuid: string
  hostId: number | null
  hostName: string | null
  hostname: string | null
  platformUser: string
  status: string
  startedAt: string
  lastActiveAt?: string | null
  endedAt: string | null
  clientIp: string | null
}

export interface CreateSessionRequest {
  hostId: number
  credentialId: number
  columns?: number
  rows?: number
}

export interface TerminalServerMessage {
  type: 'output' | 'status' | 'error' | 'resize' | 'pong'
  data?: string
  cols?: number
  rows?: number
}

// ============ 第三阶段：运维功能 ============

export interface HostInfo {
  hostname: string
  osName: string
  osVersion: string
  kernel: string
  architecture: string
  cpuModel: string
  cpuCores: number
  totalMemoryBytes: number
  uptime: string
  collectedAt: string
}

export interface DiskUsage {
  mount: string
  total: number
  used: number
  usage: number
}

export interface MetricSnapshot {
  hostId: number
  hostName: string
  cpuUsage: number
  memTotal: number
  memUsed: number
  memUsage: number
  diskTotal: number
  diskUsed: number
  diskUsage: number
  loadAverage: string
  netRxBytes: number
  netTxBytes: number
  collectedAt: string
  disks: Record<string, DiskUsage>
}

export interface MetricPoint {
  time: string
  cpuUsage: number | null
  memUsage: number | null
  diskUsage: number | null
  netRxBytes: number | null
  netTxBytes: number | null
}

export interface MetricHistory { points: MetricPoint[] }

export interface ProcessInfo {
  pid: number
  user: string
  cpu: number
  mem: number
  command: string
}

export interface ProcessList { processes: ProcessInfo[], hostName: string, total: number }

export interface ServiceInfo {
  name: string
  loadState: string
  activeState: string
  subState: string
  description: string
}

export interface ServiceList { services: ServiceInfo[], hostName: string, total: number }

export interface FileEntry {
  name: string
  path: string
  type: 'DIR' | 'FILE' | 'LINK' | 'OTHER'
  size: number
  permissions: string
  owner: string
  group: string
  modifiedAt: string
}

export interface DirectoryListing { path: string, entries: FileEntry[], total: number }

export interface FileContent { path: string, content: string, size: number, truncated: boolean }

export interface FileOpResult { success: boolean, message: string }

export interface ModuleView {
  code: string
  name: string
  description: string
  supportedOs: string
  riskLevel: string
  parameters: string[]
}

export interface ModuleRunResult {
  code: string
  moduleName: string
  result: unknown
  success: boolean
}

// ---------- 第五阶段：任务中心 ----------
export type TaskStatus = 'PENDING' | 'RUNNING' | 'SUCCESS' | 'FAILED' | 'CANCELLED'

export interface TaskView {
  id: number
  taskUuid: string
  batchId: string
  moduleCode: string
  moduleName: string
  hostId: number
  hostName: string
  status: TaskStatus
  operator: string
  clientIp: string | null
  startedAt: string | null
  finishedAt: string | null
  durationMs: number | null
  resultPreview: string | null
  errorMessage: string | null
  createdAt: string
}

export interface TaskDetail {
  id: number
  taskUuid: string
  batchId: string
  moduleCode: string
  moduleName: string
  hostName: string
  status: TaskStatus
  paramsJson: string | null
  resultJson: string | null
  errorMessage: string | null
  operator: string
  startedAt: string | null
  finishedAt: string | null
  durationMs: number | null
}

export interface BatchSubmitRequest {
  moduleCode: string
  hostIds: number[]
  credentialId: number | null
  params: Record<string, string>
}

export interface BatchSubmitResponse {
  batchId: string
  taskIds: number[]
  total: number
}

export interface BatchProgress {
  batchId: string
  total: number
  pending: number
  running: number
  success: number
  failed: number
  cancelled: number
  finished: boolean
}

// ---------- 第六阶段：告警中心与任务模板 ----------
export type AlertLevel = 'INFO' | 'WARNING' | 'CRITICAL'
export type AlertStatus = 'FIRING' | 'ACKNOWLEDGED' | 'RESOLVED'
export type AlertMetric = 'CPU' | 'MEMORY' | 'DISK' | 'LOAD'
export type AlertComparator = 'GT' | 'GE' | 'LT' | 'LE'

export interface AlertRuleView {
  id: number
  name: string
  hostId: number | null
  hostName: string | null
  metric: AlertMetric
  comparator: AlertComparator
  threshold: number
  level: AlertLevel
  enabled: boolean
  silenceMinutes: number
  description: string | null
  createdBy: string | null
  createdAt: string
  updatedAt: string
}

export interface AlertRuleRequest {
  name: string
  hostId: number | null
  metric: AlertMetric
  comparator: AlertComparator
  threshold: number
  level: AlertLevel
  enabled: boolean
  silenceMinutes: number
  description?: string
}

export interface AlertEventView {
  id: number
  ruleId: number | null
  ruleName: string | null
  hostId: number | null
  hostName: string | null
  metric: AlertMetric
  comparator: AlertComparator
  threshold: number
  actualValue: number | null
  level: AlertLevel
  message: string
  status: AlertStatus
  triggeredAt: string
  lastSeenAt: string | null
  acknowledgedAt: string | null
  acknowledgedBy: string | null
  resolvedAt: string | null
  resolvedBy: string | null
}

export interface AlertSummary {
  activeTotal: number
  critical: number
  warning: number
  info: number
  firing: number
  acknowledged: number
  totalRules: number
  enabledRules: number
  recent: AlertEventView[]
}

export interface TaskTemplateView {
  id: number
  name: string
  moduleCode: string
  moduleName: string | null
  params: Record<string, string>
  hostIds: number[]
  hostNames: string[]
  description: string | null
  createdBy: string | null
  createdAt: string
  updatedAt: string
}

export interface TaskTemplateRequest {
  name: string
  moduleCode: string
  hostIds: number[]
  params: Record<string, string>
  description?: string
}
