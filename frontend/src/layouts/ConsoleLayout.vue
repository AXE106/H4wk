<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useUserStore } from '@/stores/user'
import { useWorkbenchStore, type PageKind } from '@/stores/workbench'
import { PAGE_PATH, PATH_PAGE, PAGE_META, GLOBAL_NAV_GROUPS, HOST_OPERATION_ACTIONS, type HostActionKey } from '@/config/pages'
import { deleteHost } from '@/api/host'
import { listCredentials, testCredential } from '@/api/credential'
import { changePassword } from '@/api/auth'
import HostTreePanel from '@/components/HostTreePanel.vue'
import GlobalManagementPanel from '@/components/GlobalManagementPanel.vue'
import WorkArea from '@/components/WorkArea.vue'
import UnifiedToolbar from '@/components/UnifiedToolbar.vue'
import CommandPalette from '@/components/CommandPalette.vue'
import InspectorPanel from '@/components/InspectorPanel.vue'
import type { ConnectionTestResult, CredentialView, HostView } from '@/types'
import { t } from '@/i18n'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const workbench = useWorkbenchStore()

const toolbarRef = ref<{ openQuickConnect: (groupId?: number | null) => void } | null>(null)
const commandVisible = ref(false)
const passwordDialogVisible = ref(false)
const passwordForm = reactive({ oldPassword: '', newPassword: '' })
const connectionTestVisible = ref(false)
const connectionTestHost = ref<HostView | null>(null)
const connectionTestCredentials = ref<CredentialView[]>([])
const connectionTestCredentialId = ref<number | null>(null)
const connectionTestLoading = ref(false)
const connectionTesting = ref(false)
const connectionTestResult = ref<ConnectionTestResult | null>(null)
const canViewHosts = computed(() => userStore.can('host:view'))
const canViewManagement = computed(() => GLOBAL_NAV_GROUPS.some(group => group.pages.some(kind => workbench.canOpen(kind))))
const showInspector = computed(() => workbench.navigationMode === 'hosts' && (Boolean(workbench.selectedHostDetails) || workbench.inspectorVisible))
// A selected host is only an intent/focus. Host tools are exposed when the active
// workspace belongs to that same host, preventing toolbar actions from pointing
// at a different host than the content currently displayed.
const hostWorkspaceActive = computed(() => workbench.targetWorkspaceActive)
const activePage = computed(() => workbench.pages.find(page => page.id === workbench.activePage) || null)
const toolbarTitle = computed(() => {
  const activeWorkspace = workbench.activeWorkspace
  if ((hostWorkspaceActive.value || activeWorkspace?.type === 'home') && workbench.target?.hostName) {
    return workbench.target.hostName
  }
  return activePage.value ? t(PAGE_META[activePage.value.kind].title) : 'HAWK OPS'
})
const toolbarDetail = computed(() => {
  const target = workbench.activeTarget
  if (!target) return ''
  const pageTitle = activePage.value ? t(PAGE_META[activePage.value.kind].title) : ''
  return [pageTitle, target.hostname, t(target.status || 'UNKNOWN')].filter(Boolean).join(' · ')
})
const inspectorHost = computed(() => workbench.selectedHostDetails)

const TREE_WIDTH_KEY = 'hawk_ops_sidebar_width'
function readTreeWidth(): number {
  try {
    const value = Number(localStorage.getItem(TREE_WIDTH_KEY))
    if (Number.isFinite(value) && value >= 210 && value <= 340) return value
  } catch { /* storage unavailable */ }
  return 264
}
const treeWidth = ref(readTreeWidth())
watch(treeWidth, value => {
  try { localStorage.setItem(TREE_WIDTH_KEY, String(value)) } catch { /* storage unavailable */ }
})

let syncingRoute = false
function readRouteIntoWorkbench(): void {
  const kind = typeof route.meta.pageKind === 'string' ? route.meta.pageKind as PageKind : PATH_PAGE[route.path]
  if (!kind) return
  const hostIdValue = Number(route.query.hostId)
  const hostId = Number.isFinite(hostIdValue) && hostIdValue > 0 ? hostIdValue : undefined
  const sessionUuid = typeof route.query.sessionUuid === 'string' ? route.query.sessionUuid : undefined
  if (kind === 'hosts') {
    const status = route.query.status
    workbench.setHostStatusFilter(status === 'ONLINE' || status === 'OFFLINE' || status === 'UNKNOWN' ? status : null)
  }
  const page = workbench.openPage(kind, { hostId, sessionUuid })
  if (!page && PAGE_META[kind].scope === 'host') {
    const resolvedHostId = hostId ?? workbench.activeTarget?.hostId
    if (!resolvedHostId) {
      void router.replace(PAGE_PATH.workbench)
      return
    }
    const availability = workbench.getPageAvailability(kind, { hostId: resolvedHostId, sessionUuid })
    if (availability === 'session-required') {
      void router.replace({ path: PAGE_PATH.sessions, query: { hostId: String(resolvedHostId) } })
    } else if (availability === 'host-unavailable') {
      void router.replace(PAGE_PATH.hosts)
    } else if (availability === 'forbidden') {
      void router.replace('/403')
    } else if (availability === 'host-required') {
      void router.replace(PAGE_PATH.workbench)
    }
  }
}

function syncWorkbenchToRoute(): void {
  const page = workbench.pages.find(item => item.id === workbench.activePage)
  if (!page) return
  const query: Record<string, string> = {}
  if (page.hostId) query.hostId = String(page.hostId)
  if (page.sessionUuid) query.sessionUuid = page.sessionUuid
  if (page.kind === 'hosts' && workbench.hostStatusFilter) query.status = workbench.hostStatusFilter
  const currentQuery = Object.fromEntries(Object.entries(route.query).filter(([, value]) => typeof value === 'string'))
  if (route.path === PAGE_PATH[page.kind] && JSON.stringify(currentQuery) === JSON.stringify(query)) return
  syncingRoute = true
  void router.replace({ path: PAGE_PATH[page.kind], query }).finally(() => { syncingRoute = false })
}

watch(() => route.fullPath, () => { if (!syncingRoute) readRouteIntoWorkbench() }, { immediate: true })
watch(() => [workbench.activePage, workbench.hostStatusFilter], syncWorkbenchToRoute, { flush: 'post' })

function openAddHost(groupId: number | null = null): void {
  toolbarRef.value?.openQuickConnect(groupId)
}

function openHostOperation(key: HostActionKey, explicitHost?: HostView, explicitSessionUuid?: string | null): void {
  const action = HOST_OPERATION_ACTIONS.find(item => item.key === key)
  if (!action) return

  // Sidebar, command palette, keyboard shortcuts and host-scoped actions all
  // enter through this dispatcher. An explicit host is reserved for row actions.
  const active = workbench.activeTarget
  const hostId = explicitHost?.id ?? active?.hostId
  if (hostId === undefined) {
    ElMessage.info(t('请先打开一台主机的工作区'))
    return
  }
  const sessionUuid = explicitSessionUuid ||
    (active?.hostId === hostId ? active.sessionUuid : null) ||
    workbench.getPreferredSessionUuid(hostId)
  const availability = workbench.getHostActionAvailability(action, hostId, sessionUuid)

  if (availability === 'session-required') {
    ElMessage.info(t('当前主机没有活动 SSH 会话，请在会话管理中建立连接'))
    workbench.openPage('sessions')
    return
  }
  if (availability === 'host-unavailable') {
    ElMessage.info(t('当前主机不可用，请先测试连接'))
    return
  }
  if (availability === 'forbidden') {
    ElMessage.info(t('当前账号没有执行此操作的权限'))
    return
  }
  if (availability !== 'available') return

  if (action.subView) workbench.processSubView = action.subView
  workbench.openPage(action.pageKind, {
    hostId,
    hostName: explicitHost?.name || active?.hostName || workbench.hostsById[hostId]?.name || null,
    sessionUuid: action.pageKind === 'terminal' ? sessionUuid : null
  })
}

function handleWorkspaceCommand(command: string): void {
  if (command === 'close-active-workspace') {
    workbench.closeWorkspace(workbench.activeWorkspaceId)
  } else if (command === 'toggle-workarea') {
    workbench.workAreaCollapsed = !workbench.workAreaCollapsed
  } else if (command === 'reset-layout') {
    workbench.resetLayout()
    treeWidth.value = 264
  } else if (command === 'split-vertical' || command === 'split-horizontal') {
    const otherPageId = [...workbench.pages].reverse().find(page => page.id !== workbench.activePage)?.id
    if (otherPageId) workbench.splitPages(otherPageId, command === 'split-vertical' ? 'vertical' : 'horizontal')
  } else if (command === 'clear-split') {
    workbench.clearSplit()
  } else {
    workbench.activateWorkspace(command)
  }
}

function onSelectHost(host: HostView, sessionUuid: string | null): void {
  workbench.selectHostContext(host, sessionUuid)
}

function onOpenHost(host: HostView, sessionUuid: string | null): void {
  if (workbench.isHostUnavailable(host.id, sessionUuid)) {
    onSelectHost(host, sessionUuid)
    return
  }
  // openHostWorkspace activates this host and updates the context atomically.
  workbench.openHostWorkspace({ ...host, sessionUuid })
}

async function prepareConnectionTest(host: HostView): Promise<void> {
  connectionTestHost.value = host
  connectionTestVisible.value = true
  connectionTestLoading.value = true
  connectionTestCredentials.value = []
  connectionTestCredentialId.value = null
  connectionTestResult.value = null
  try {
    const credentials = await listCredentials(host.id)
    connectionTestCredentials.value = credentials
    connectionTestCredentialId.value = credentials[0]?.id ?? null
    if (!credentials.length) {
      connectionTestVisible.value = false
      ElMessage.info(t('该主机没有已保存的凭据，请先添加凭据'))
    }
  } catch {
    connectionTestVisible.value = false
  } finally {
    connectionTestLoading.value = false
  }
}

async function runConnectionTest(): Promise<void> {
  const host = connectionTestHost.value
  const credentialId = connectionTestCredentialId.value
  if (!host || credentialId === null || connectionTesting.value) return
  connectionTesting.value = true
  connectionTestResult.value = null
  try {
    const result = await testCredential(host.id, credentialId)
    connectionTestResult.value = result
    if (result.success) {
      ElMessage.success(t('连接成功 · {n} ms', { n: result.elapsedMs }))
    } else {
      ElMessage.warning(result.detail || t('连接测试失败'))
    }
    workbench.refreshHostTree()
  } catch {
    // API interceptor reports the error. Keep the dialog open so another credential can be tested.
  } finally {
    connectionTesting.value = false
  }
}

async function dispatchAction(key: string, host?: HostView, explicitSessionUuid?: string | null): Promise<void> {
  // Application-level controls.
  if (key === 'toggle-tree') {
    workbench.treeVisible = !workbench.treeVisible
    return
  }
  if (key === 'toggle-inspector') {
    workbench.inspectorVisible = !workbench.inspectorVisible
    return
  }
  if (key === 'command') {
    commandVisible.value = true
    return
  }
  if (key === 'host-saved') {
    workbench.refreshHostTree()
    return
  }
  if (key === 'tasks') {
    workbench.openPage('tasks')
    return
  }
  if (key === 'workbench') {
    workbench.openPage('workbench')
    return
  }
  if (key === 'logout') {
    try {
      await ElMessageBox.confirm(t('确定要退出登录吗？'), t('提示'), { type: 'warning' })
      await userStore.logout()
      await router.push('/login')
    } catch { /* canceled */ }
    return
  }
  if (key === 'change-password') {
    passwordForm.oldPassword = ''
    passwordForm.newPassword = ''
    passwordDialogVisible.value = true
    return
  }
  if (key === 'copy-target') {
    const address = workbench.target?.hostname
    if (!address) { ElMessage.info(t('尚未选择主机')); return }
    try { await navigator.clipboard.writeText(address); ElMessage.success(t('地址已复制')) }
    catch { ElMessage.warning(t('复制失败，请检查剪贴板权限')) }
    return
  }
  if (key === 'about') {
    await ElMessageBox.alert('HAWK OPS · Remote Operations Workbench · v0.1.0', t('关于'), { confirmButtonText: t('知道了') }).catch(() => undefined)
    return
  }
  if (key === 'quick-connect') {
    toolbarRef.value?.openQuickConnect()
    return
  }

  // Host selection/opening and host-row commands share the same context update.
  if (key === 'select-host' && host) {
    onOpenHost(host, explicitSessionUuid ?? workbench.getPreferredSessionUuid(host.id))
    return
  }
  if (key === 'open' && host) {
    onOpenHost(host, explicitSessionUuid ?? workbench.getPreferredSessionUuid(host.id))
    return
  }

  if (host) {
    const sessionUuid = explicitSessionUuid ?? workbench.getPreferredSessionUuid(host.id)
    workbench.selectHostContext(host, sessionUuid)

    if (key === 'test-connection') {
      await prepareConnectionTest(host)
      return
    }
    if (key === 'edit') {
      workbench.inspectorVisible = true
      return
    }
    if (key === 'delete') {
      try {
        await ElMessageBox.confirm(
          t('确定删除主机“{name}”吗？关联的凭据和任务记录将无法恢复。', { name: host.name }),
          t('警告'), { type: 'warning' }
        )
        await deleteHost(host.id)
        workbench.removeHost(host.id)
        workbench.refreshHostTree()
        ElMessage.success(t('主机已删除'))
      } catch { /* canceled */ }
      return
    }
    if (key === 'new-session') {
      workbench.requestNewSession()
      return
    }
    if (HOST_OPERATION_ACTIONS.some(action => action.key === key)) {
      openHostOperation(key as HostActionKey, host, sessionUuid)
      return
    }
    return
  }

  if (HOST_OPERATION_ACTIONS.some(action => action.key === key)) {
    openHostOperation(key as HostActionKey)
    return
  }
  if (key === 'new-session') {
    workbench.requestNewSession()
    return
  }
  if (key in PAGE_META) {
    const kind = key as PageKind
    if (PAGE_META[kind].scope === 'host') {
      const action = HOST_OPERATION_ACTIONS.find(item => item.pageKind === kind && item.key !== 'service')
      if (action) openHostOperation(action.key)
      return
    }
    workbench.openPage(kind)
  }
}

async function submitPassword(): Promise<void> {
  if (!passwordForm.oldPassword || passwordForm.newPassword.length < 8) {
    ElMessage.warning(t('请输入当前密码和至少 8 位的新密码'))
    return
  }
  try {
    await changePassword(passwordForm.oldPassword, passwordForm.newPassword)
    ElMessage.success(t('密码修改成功'))
    passwordDialogVisible.value = false
  } catch { /* request interceptor handles errors */ }
}

function onGlobalKeydown(event: KeyboardEvent): void {
  const target = event.target as HTMLElement | null
  if (target?.isContentEditable || ['INPUT', 'TEXTAREA', 'SELECT'].includes(target?.tagName || '')) return
  const command = event.metaKey || event.ctrlKey
  const key = event.key.toLowerCase()
  if (command && key === 'k') {
    event.preventDefault()
    commandVisible.value = !commandVisible.value
    return
  }
  if (!command) return
  if (key === '\\') {
    event.preventDefault()
    workbench.treeVisible = !workbench.treeVisible
  } else if (key === 'i') {
    event.preventDefault()
    workbench.inspectorVisible = !workbench.inspectorVisible
  } else if (workbench.activeTarget) {
    const action = HOST_OPERATION_ACTIONS.find(item =>
      item.shortcut === key && item.surfaces.includes('sidebar')
    )
    if (action) {
      event.preventDefault()
      void dispatchAction(action.key)
    }
  }
}

function onResize(): void {
  if (window.innerWidth < 880 && workbench.treeVisible) workbench.treeVisible = false
}

onMounted(() => {
  if (!userStore.profile) void userStore.loadProfile().catch(() => undefined)
  window.addEventListener('keydown', onGlobalKeydown)
  window.addEventListener('resize', onResize)
  onResize()
  syncWorkbenchToRoute()
})
onBeforeUnmount(() => {
  window.removeEventListener('keydown', onGlobalKeydown)
  window.removeEventListener('resize', onResize)
})
</script>

<template>
  <div class="console-shell">
    <UnifiedToolbar
      ref="toolbarRef"
      :title="toolbarTitle"
      :target-detail="toolbarDetail"
      :inspector-visible="workbench.inspectorVisible"
      :show-inspector="showInspector"
      @action="dispatchAction"
      @workspace-command="handleWorkspaceCommand"
    />

    <div class="shell-body">
      <aside v-if="workbench.treeVisible && (canViewHosts || canViewManagement)" class="tree-slot" :style="{ width: `${treeWidth}px` }">
        <div :class="['sidebar-mode-switch', { single: !canViewHosts || !canViewManagement }]" role="group" :aria-label="$t('导航范围')">
          <button v-if="canViewHosts" type="button" :class="{ active: workbench.navigationMode === 'hosts' }" @click="workbench.setNavigationMode('hosts')">{{ $t('主机运维') }}</button>
          <button v-if="canViewManagement" type="button" :class="{ active: workbench.navigationMode === 'management' }" @click="workbench.setNavigationMode('management')">{{ $t('全局管理') }}</button>
        </div>
        <HostTreePanel v-if="workbench.navigationMode === 'hosts' && canViewHosts" @add-host="openAddHost" @select-host="onSelectHost" @open-host="onOpenHost" @command="dispatchAction" />
        <GlobalManagementPanel v-else-if="workbench.navigationMode === 'management' && canViewManagement" />
      </aside>
      <main class="main-canvas"><WorkArea /></main>
      <InspectorPanel
        v-if="workbench.inspectorVisible && workbench.navigationMode === 'hosts'"
        :host="inspectorHost"
        @updated="workbench.refreshHostTree()"
      />
    </div>

    <CommandPalette v-model="commandVisible" @select="dispatchAction" />

    <el-dialog v-model="connectionTestVisible" :title="$t('测试 SSH 连接')" width="420px" destroy-on-close>
      <div class="connection-test-host">
        <strong>{{ connectionTestHost?.name }}</strong>
        <code>{{ connectionTestHost?.hostname }}:{{ connectionTestHost?.port }}</code>
      </div>
      <el-form label-position="top">
        <el-form-item :label="$t('使用凭据')">
          <el-select v-model="connectionTestCredentialId" style="width: 100%" :loading="connectionTestLoading" :placeholder="$t('选择凭据')">
            <el-option v-for="item in connectionTestCredentials" :key="item.id" :label="`${item.name} · ${item.username}`" :value="item.id" />
          </el-select>
        </el-form-item>
      </el-form>
      <div v-if="connectionTestResult" class="connection-test-result" :class="{ success: connectionTestResult.success, failed: !connectionTestResult.success }">
        <el-icon><CircleCheck v-if="connectionTestResult.success" /><WarningFilled v-else /></el-icon>
        <span>{{ connectionTestResult.success ? $t('连接成功') : $t('连接失败') }}</span>
        <code>{{ connectionTestResult.elapsedMs }} ms</code>
      </div>
      <template #footer>
        <el-button @click="connectionTestVisible = false">{{ $t('关闭') }}</el-button>
        <el-button type="primary" :loading="connectionTesting" :disabled="connectionTestCredentialId === null || connectionTestLoading" @click="runConnectionTest">{{ $t('测试连接') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="passwordDialogVisible" :title="$t('修改密码')" width="380px">
      <el-form label-position="top">
        <el-form-item :label="$t('当前密码')"><el-input v-model="passwordForm.oldPassword" type="password" show-password /></el-form-item>
        <el-form-item :label="$t('新密码')"><el-input v-model="passwordForm.newPassword" type="password" show-password /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="passwordDialogVisible = false">{{ $t('取消') }}</el-button>
        <el-button type="primary" @click="submitPassword">{{ $t('确定') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.console-shell { display: flex; flex-direction: column; width: 100%; height: 100vh; height: 100dvh; overflow: hidden; background: var(--app-bg); color: var(--text-primary); }
.shell-body { position: relative; display: flex; flex: 1; min-height: 0; overflow: hidden; }
.tree-slot { display: flex; flex: none; flex-direction: column; min-width: 0; overflow: hidden; border-right: 1px solid var(--border); background: var(--surface-sidebar); animation: hawk-drawer-left var(--motion-layout) var(--ease-enter) both; }
.sidebar-mode-switch { display: grid; flex: none; grid-template-columns: 1fr 1fr; gap: 3px; margin: var(--space-3) var(--space-3) var(--space-2); padding: 3px; border: 1px solid var(--border-light); border-radius: var(--radius-md); background: var(--surface-2); }
.sidebar-mode-switch.single { grid-template-columns: 1fr; }
.sidebar-mode-switch button { height: 30px; padding: 0 8px; border: 1px solid transparent; border-radius: var(--radius-sm); background: transparent; color: var(--text-muted); cursor: pointer; font: inherit; font-size: var(--font-size-xs); font-weight: 550; transition: background var(--motion-fast) var(--ease-standard), color var(--motion-fast) var(--ease-standard); }
.sidebar-mode-switch button:hover { color: var(--text-primary); }
.sidebar-mode-switch button.active { border-color: var(--border-light); background: var(--surface-1); color: var(--text-primary); font-weight: 650; box-shadow: var(--shadow-1); }
.main-canvas { flex: 1; min-width: 0; min-height: 0; overflow: hidden; background: var(--content-surface); }
.connection-test-host { display: flex; flex-direction: column; gap: 5px; margin-bottom: var(--space-5); }
.connection-test-host strong { color: var(--text-primary); font-size: var(--font-size-md); }
.connection-test-host code { color: var(--text-muted); font: var(--font-size-xs) var(--font-mono); }
.connection-test-result { display: flex; align-items: center; gap: var(--space-2); padding: 11px 12px; border: 1px solid transparent; border-radius: var(--radius-md); font-size: var(--font-size-sm); }
.connection-test-result.success { border-color: color-mix(in srgb, var(--success) 20%, transparent); background: var(--success-soft); color: var(--success); }
.connection-test-result.failed { border-color: color-mix(in srgb, var(--danger) 20%, transparent); background: var(--danger-soft); color: var(--danger); }
.connection-test-result code { margin-left: auto; font: var(--font-size-xs) var(--font-mono); }
@media (max-width: 1050px) {
  .tree-slot { position: absolute; z-index: var(--z-sidebar); top: 0; bottom: 0; left: 0; box-shadow: var(--shadow-3); }
}
</style>
