<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { closeSession, createSession, listActiveSessions } from '@/api/session'
import HostCredentialPicker from '@/components/HostCredentialPicker.vue'
import StatusTag from '@/components/StatusTag.vue'
import EmptyState from '@/components/EmptyState.vue'
import { useWorkbenchStore, type PanelKind } from '@/stores/workbench'
import { useDashboardStore } from '@/stores/dashboard'
import { useUserStore } from '@/stores/user'
import type { SessionView } from '@/types'
import { t } from '@/i18n'

const workbench = useWorkbenchStore()
const dashboardStore = useDashboardStore()
const userStore = useUserStore()
const canCreateSession = computed(() =>
  userStore.can('ssh:connect') && userStore.can('host:view') && userStore.can('credential:view')
)
const sessions = ref<SessionView[]>([])
const keyword = ref('')
const loading = ref(false)
const selection = ref<SessionView[]>([])
const current = computed(() => {
  const uuid = workbench.target?.sessionUuid
  return uuid ? sessions.value.find(row => row.uuid === uuid) || null : null
})
const dialogVisible = ref(false)
const creating = ref(false)
const form = reactive({ hostId: null as number | null, credentialId: null as number | null })
const searchRef = ref<{ focus: () => void } | null>(null)
const context = reactive({
  visible: false,
  x: 0,
  y: 0,
  row: null as SessionView | null
})
const now = ref(Date.now())

let timer: number | undefined
let clock: number | undefined
let inFlight = false
let disposed = false

function refreshDashboardStats(): void {
  dashboardStore.invalidate()
  void dashboardStore.load(true)
}

const filtered = computed(() => {
  const q = keyword.value.trim().toLowerCase()
  if (!q) return sessions.value
  return sessions.value.filter(row =>
    [row.hostName, row.hostname, row.platformUser, row.clientIp, row.status]
      .some(value => (value || '').toLowerCase().includes(q))
  )
})

const contextActions = computed(() => {
  const row = context.row
  if (!row) return [] as { key: string; label: string; icon: string; danger?: boolean; divided?: boolean }[]
  const actions = [
    { key: 'terminal', label: t('打开终端'), icon: 'Terminal', permission: 'ssh:connect' },
    { key: 'monitor', label: t('关联监控面板'), icon: 'TrendCharts', permission: 'ops:monitor', requires: ['host:view', 'credential:view'] },
    { key: 'close', label: t('关闭会话'), icon: 'CircleClose', permission: 'ssh:connect', danger: true, divided: true }
  ]
  return actions.filter(action => userStore.can(action.permission) && (action.requires?.every(permission => userStore.can(permission)) ?? true))
})

async function loadData(silent = false): Promise<void> {
  if (inFlight) return
  inFlight = true
  if (!silent) loading.value = true
  try {
    const list = await listActiveSessions()
    if (disposed) return
    sessions.value = list
    workbench.setActiveSessions(list)
    if (selection.value.length) {
      const ids = new Set(list.map(item => item.uuid))
      selection.value = selection.value.filter(item => ids.has(item.uuid))
    }
  } catch {
    // 错误由请求拦截器统一处理
  } finally {
    inFlight = false
    if (!silent) loading.value = false
  }
}

function rowClass({ row }: { row: SessionView }): string {
  return row.uuid === workbench.target?.sessionUuid ? 'target-row' : ''
}

function onCurrentChange(row: SessionView | null): void {
  if (!row) {
    workbench.clearTarget()
    return
  }
  if (row.hostId !== null) workbench.selectHostContext({ id: row.hostId, name: row.hostName, hostname: row.hostname }, row.uuid)
}

function onRowClick(row: SessionView): void {
  onCurrentChange(row)
}

function openTerminal(row: SessionView): void {
  if (!userStore.can('ssh:connect')) return
  onCurrentChange(row)
  workbench.openPage('terminal', {
    hostId: row.hostId,
    hostName: row.hostName,
    sessionUuid: row.uuid
  })
}

function openPanel(kind: PanelKind, row: SessionView | null = context.row): void {
  if (!row) return
  onCurrentChange(row)
  workbench.openPage(kind, {
    hostId: row.hostId,
    hostName: row.hostName,
    sessionUuid: kind === 'terminal' ? row.uuid : null
  })
  closeContext()
}

function onRowContextMenu(row: SessionView, _column: unknown, event: MouseEvent): void {
  event.preventDefault()
  context.row = row
  context.visible = true
  const width = 184
  const height = 156
  context.x = Math.min(event.clientX, window.innerWidth - width - 8)
  context.y = Math.min(event.clientY, window.innerHeight - height - 8)
}

function closeContext(): void {
  context.visible = false
  context.row = null
}

async function runContext(key: string): Promise<void> {
  const row = context.row
  if (!row) return
  closeContext()
  if (key === 'close') {
    await remove(row)
    return
  }
  openPanel(key as PanelKind, row)
}

function openCreate(): void {
  form.hostId = workbench.target?.hostId || null
  form.credentialId = null
  dialogVisible.value = true
}

async function submit(): Promise<void> {
  if (!form.hostId || !form.credentialId) {
    ElMessage.warning(t('请选择主机和凭据'))
    return
  }
  creating.value = true
  try {
    const session = await createSession({
      hostId: form.hostId,
      credentialId: form.credentialId,
      columns: 120,
      rows: 32
    })
    dialogVisible.value = false
    ElMessage.success(t('SSH 会话创建成功'))
    await loadData()
    workbench.refreshHostTree()
    refreshDashboardStats()
    const fresh = sessions.value.find(item => item.uuid === session.uuid) || session
    onCurrentChange(fresh)
    workbench.openPage('terminal', {
      hostId: fresh.hostId,
      hostName: fresh.hostName,
      sessionUuid: fresh.uuid
    })
  } catch {
    // 错误由请求拦截器统一处理
  } finally {
    creating.value = false
  }
}

async function remove(row: SessionView): Promise<void> {
  try {
    await ElMessageBox.confirm(t('确定关闭到 {host} 的会话吗？', { host: row.hostName || row.hostname || row.uuid }), t('确认'), { type: 'warning' })
    await closeSession(row.uuid)
    workbench.closeSessionPages(row.uuid)
    ElMessage.success(t('会话已关闭'))
    workbench.refreshHostTree()
    if (workbench.target?.sessionUuid === row.uuid && row.hostId) {
      workbench.selectHostContext({ id: row.hostId, name: row.hostName, hostname: row.hostname }, null)
    }
    await loadData()
    refreshDashboardStats()
  } catch {
    // 用户取消或由拦截器处理
  }
}

async function closeSelected(): Promise<void> {
  const rows = selection.value
  if (!rows.length) return
  try {
    await ElMessageBox.confirm(t('确定关闭选中的 {n} 个会话吗？', { n: rows.length }), t('批量关闭'), { type: 'warning' })
    await Promise.all(rows.map(row => closeSession(row.uuid)))
    rows.forEach(row => workbench.closeSessionPages(row.uuid))
    ElMessage.success(t('已关闭 {n} 个会话', { n: rows.length }))
    workbench.refreshHostTree()
    if (rows.some(row => row.uuid === workbench.target?.sessionUuid)) {
      const row = rows.find(item => item.uuid === workbench.target?.sessionUuid)
      if (row?.hostId) workbench.selectHostContext({ id: row.hostId, name: row.hostName, hostname: row.hostname }, null)
    }
    selection.value = []
    await loadData()
    refreshDashboardStats()
  } catch {
    // 用户取消或由拦截器处理
  }
}

function onSelectionChange(rows: SessionView[]): void {
  selection.value = rows
}

function durationText(value: string): string {
  const diff = Math.max(0, now.value - new Date(value).getTime())
  const minutes = Math.floor(diff / 60000)
  if (minutes < 1) return t('< 1 分钟')
  if (minutes < 60) return t('{n} 分钟', { n: minutes })
  const hours = Math.floor(minutes / 60)
  const rest = minutes % 60
  if (hours < 24) return rest ? t('{h} 小时 {m} 分', { h: hours, m: rest }) : t('{h} 小时', { h: hours })
  return t('{d} 天 {h} 小时', { d: Math.floor(hours / 24), h: hours % 24 })
}

function activeText(value: string | null | undefined): string {
  if (!value) return '-'
  const diff = Math.max(0, now.value - new Date(value).getTime())
  if (diff < 30000) return t('刚刚')
  if (diff < 60000) return t('秒前', { n: Math.floor(diff / 1000) })
  if (diff < 3600000) return t('分钟前', { n: Math.floor(diff / 60000) })
  return new Date(value).toLocaleString()
}

function formatTime(value: string | null): string {
  return value ? new Date(value).toLocaleString() : '-'
}

function onKeydown(event: KeyboardEvent): void {
  const target = event.target as HTMLElement | null
  const typing = target && ['INPUT', 'TEXTAREA'].includes(target.tagName)
  if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'f') {
    event.preventDefault()
    searchRef.value?.focus()
    return
  }
  if (typing) return
  if (event.key === 'Enter' && current.value) {
    event.preventDefault()
    openTerminal(current.value)
  }
  if (event.key === 'Escape') closeContext()
}

watch(() => workbench.sessionCreateRequested, (requested) => {
  if (!requested) return
  openCreate()
  workbench.consumeSessionCreateRequest()
}, { immediate: true })

onMounted(() => {
  void loadData()
  // 轮询保持静默，避免表格遮罩闪烁；并发锁防止请求叠加
  timer = window.setInterval(() => void loadData(true), 10000)
  clock = window.setInterval(() => { now.value = Date.now() }, 30000)
  document.addEventListener('click', closeContext)
  document.addEventListener('keydown', onKeydown)
})

onBeforeUnmount(() => {
  disposed = true
  if (timer) window.clearInterval(timer)
  if (clock) window.clearInterval(clock)
  document.removeEventListener('click', closeContext)
  document.removeEventListener('keydown', onKeydown)
})
</script>

<template>
  <div class="session-panel">
    <div class="session-toolbar">
      <el-input
        ref="searchRef"
        v-model="keyword"
        :placeholder="$t('搜索主机 / 用户 / IP（Ctrl+F）')"
        clearable
        class="search"
      >
        <template #prefix><el-icon><Search /></el-icon></template>
      </el-input>
      <el-button size="small" :loading="loading" @click="loadData()">
        <el-icon><Refresh /></el-icon>{{ $t('刷新') }}
      </el-button>
      <el-button
        v-if="userStore.can('ssh:connect') && selection.length"
        size="small"
        type="danger"
        plain
        @click="closeSelected"
      >
        {{ $t('关闭选中（{n}）', { n: selection.length }) }}
      </el-button>
      <div class="spacer" />
      <el-button v-if="canCreateSession" size="small" type="primary" @click="openCreate">
        <el-icon><Plus /></el-icon>{{ $t('新建会话') }}
      </el-button>
    </div>

    <div class="table-wrap">
      <el-table
        :data="filtered"
        v-loading="loading"
        row-key="uuid"
        size="small"
        :row-class-name="rowClass"
        style="width: 100%"
        height="100%"
        @row-click="onRowClick"
        @row-dblclick="openTerminal"
        @row-contextmenu="onRowContextMenu"
        @selection-change="onSelectionChange"
      >
        <el-table-column v-if="userStore.can('ssh:connect')" type="selection" width="38" />
        <el-table-column :label="$t('目标主机')" min-width="250">
          <template #default="{ row }">
            <div class="host-cell">
              <span class="status-dot status-ONLINE" />
              <div class="host-text">
                <span class="host-name">{{ row.hostName || $t('主机 #{id}', { id: row.hostId ?? '-' }) }}</span>
                <span class="host-addr">{{ row.hostname || $t('地址未知') }}</span>
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="platformUser" :label="$t('操作用户')" width="110" />
        <el-table-column :label="$t('状态')" width="96">
          <template #default="{ row }"><StatusTag :status="row.status" :label="$t('在线')" /></template>
        </el-table-column>
        <el-table-column :label="$t('在线时长')" width="112">
          <template #default="{ row }">
            <span :title="$t('开始于 {time}', { time: formatTime(row.startedAt) })">{{ durationText(row.startedAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column :label="$t('最后活动')" width="112">
          <template #default="{ row }">{{ activeText(row.lastActiveAt) }}</template>
        </el-table-column>
        <el-table-column prop="clientIp" :label="$t('客户端 IP')" width="128">
          <template #default="{ row }">{{ row.clientIp || '-' }}</template>
        </el-table-column>
        <el-table-column v-if="userStore.can('ssh:connect')" :label="$t('操作')" width="118" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click.stop="openTerminal(row)">{{ $t('终端') }}</el-button>
            <el-button link type="danger" size="small" @click.stop="remove(row)">{{ $t('关闭') }}</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <EmptyState icon="Link" :title="$t('暂无活跃会话')" />
        </template>
      </el-table>
    </div>

    <Teleport to="body">
      <div
        v-if="context.visible"
        class="context-menu"
        :style="{ left: context.x + 'px', top: context.y + 'px' }"
        @click.stop
      >
        <div class="context-title">{{ context.row?.hostName || $t('目标主机') }}</div>
        <template v-for="action in contextActions" :key="action.key">
          <div v-if="action.divided" class="context-divider" />
          <button
            type="button"
            class="context-item"
            :class="{ danger: action.danger }"
            @click="runContext(action.key)"
          >
            <el-icon><component :is="action.icon" /></el-icon>
            <span>{{ action.label }}</span>
          </button>
        </template>
      </div>
    </Teleport>

    <el-dialog v-model="dialogVisible" :title="$t('新建 SSH 会话')" width="520px">
      <el-form label-position="top">
        <el-form-item :label="$t('主机与凭据')">
          <HostCredentialPicker
            v-model:host-id="form.hostId"
            v-model:credential-id="form.credentialId"
            :host-placeholder="$t('请选择目标主机')"
            :credential-placeholder="$t('请选择认证凭据')"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">{{ $t('取消') }}</el-button>
        <el-button type="primary" :loading="creating" @click="submit">{{ $t('连接') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.session-panel {
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: var(--surface-1);
}
.session-toolbar {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  min-height: 30px;
  padding: var(--space-1) var(--space-2);
  border-bottom: 1px solid var(--border-light);
  background: var(--surface-2);
  flex-wrap: wrap;
}
.search { width: 240px; max-width: min(240px, 42vw); }
.spacer { flex: 1; }
.table-wrap {
  flex: 1;
  min-height: 0;
}
.host-cell {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.host-cell :deep(.status-dot) { flex: none; }
.host-text {
  display: flex;
  flex-direction: column;
  min-width: 0;
  line-height: 1.25;
}
.host-name {
  font-weight: 600;
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.host-addr {
  font-size: var(--fs-xs);
  color: var(--text-faint);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
:deep(.el-table__row) {
  cursor: pointer;
}
:deep(.el-table__row.target-row > td.el-table__cell) {
  background: var(--brand-soft);
}
.context-menu {
  position: fixed;
  z-index: 3000;
  width: 188px;
  padding: 6px;
  background: var(--surface-1);
  border: 1px solid var(--border);
  border-radius: var(--radius-md);
  box-shadow: var(--shadow-pop);
}
.context-title {
  padding: 6px 10px 8px;
  font-size: 12px;
  color: var(--text-muted);
  border-bottom: 1px solid var(--border-light);
  margin-bottom: 4px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.context-item {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 7px 10px;
  border: none;
  background: transparent;
  color: var(--text-regular);
  font: inherit;
  font-size: 13px;
  text-align: left;
  border-radius: var(--radius-sm);
  cursor: pointer;
}
.context-item:hover {
  background: var(--surface-2);
  color: var(--brand);
}
.context-item.danger {
  color: var(--danger);
}
.context-item.danger:hover {
  background: var(--danger-soft);
}
.context-divider {
  height: 1px;
  margin: 4px 6px;
  background: var(--border-light);
}
</style>
