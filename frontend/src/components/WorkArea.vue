<script setup lang="ts">
import { computed, defineAsyncComponent, ref, watch, type Component } from 'vue'
import { useWorkbenchStore, type PageKind, type PageTab } from '@/stores/workbench'
import { HOST_OPERATION_ACTIONS } from '@/config/pages'

const workbench = useWorkbenchStore()
const visitedPageIds = ref(new Set<string>())

const components: Record<PageKind, Component> = {
  workbench: defineAsyncComponent(() => import('@/views/workbench/WorkbenchHomeView.vue')),
  dashboard: defineAsyncComponent(() => import('@/views/dashboard/DashboardView.vue')),
  hosts: defineAsyncComponent(() => import('@/views/hosts/HostListView.vue')),
  groups: defineAsyncComponent(() => import('@/views/hosts/GroupListView.vue')),
  credentials: defineAsyncComponent(() => import('@/views/credentials/CredentialView.vue')),
  sessions: defineAsyncComponent(() => import('@/views/sessions/SessionTablePanel.vue')),
  terminal: defineAsyncComponent(() => import('@/views/terminal/TerminalView.vue')),
  monitor: defineAsyncComponent(() => import('@/views/monitor/MonitorView.vue')),
  process: defineAsyncComponent(() => import('@/views/process/ProcessView.vue')),
  files: defineAsyncComponent(() => import('@/views/files/FileManagerView.vue')),
  modules: defineAsyncComponent(() => import('@/views/modules/ModuleCenterView.vue')),
  tasks: defineAsyncComponent(() => import('@/views/tasks/TaskCenterView.vue')),
  templates: defineAsyncComponent(() => import('@/views/tasks/TaskTemplateView.vue')),
  alerts: defineAsyncComponent(() => import('@/views/alerts/AlertCenterView.vue')),
  audit: defineAsyncComponent(() => import('@/views/audit/AuditView.vue')),
  users: defineAsyncComponent(() => import('@/views/system/UserListView.vue'))
}

const activeWorkspace = computed(() => workbench.activeWorkspace)
const activePage = computed(() => workbench.pages.find(page => page.id === workbench.activePage) || null)
const splitPageModels = computed(() => activeWorkspace.value?.splitPageIds
  ?.map(id => activeWorkspace.value?.pages.find(page => page.id === id))
  .filter((page): page is PageTab => Boolean(page)) || [])
const selectedTarget = computed(() => workbench.target)
const selectedTargetUnavailable = computed(() => {
  const target = selectedTarget.value
  return !target || workbench.isHostUnavailable(target.hostId, target.sessionUuid)
})
const selectedHostCanOpenWorkspace = computed(() => {
  const hostId = selectedTarget.value?.hostId
  return hostId !== undefined && HOST_OPERATION_ACTIONS.some(action =>
    action.surfaces.includes('sidebar') && workbench.getHostActionAvailability(action, hostId) === 'available'
  )
})
const targetNeedsWorkspace = computed(() => {
  const target = selectedTarget.value
  const workspace = activeWorkspace.value
  // A remembered host selection must not replace a global management page.
  return Boolean(target && workspace?.type !== 'console' && (
    workspace?.type === 'home' ||
    (workspace?.type === 'host' && (!workbench.targetWorkspaceActive || selectedTargetUnavailable.value))
  ))
})

watch(
  () => [workbench.activeWorkspaceId, workbench.activeWorkspace?.activePageId || ''],
  ([, pageId]) => { if (typeof pageId === 'string' && pageId) visitedPageIds.value.add(pageId) },
  { immediate: true }
)
watch(splitPageModels, pages => pages.forEach(page => visitedPageIds.value.add(page.id)), { immediate: true })

function pageProps(page: { kind: PageKind; hostId: number | null; sessionUuid: string | null }): Record<string, unknown> {
  if (page.kind === 'terminal') return { embedded: true, sessionUuid: page.sessionUuid }
  if (page.kind === 'alerts') return { embedded: true }
  if (['monitor', 'process', 'files', 'modules'].includes(page.kind)) {
    return { embedded: true, targetHostId: page.hostId, ...(page.kind === 'process' ? { initialSubView: workbench.processSubView } : {}) }
  }
  return {}
}

function openSelectedHost(): void {
  const target = selectedTarget.value
  if (!target || selectedTargetUnavailable.value) return
  workbench.openHostWorkspace({
    id: target.hostId,
    name: target.hostName || target.hostname || `Host ${target.hostId}`,
    hostname: target.hostname,
    status: target.status || 'UNKNOWN',
    sessionUuid: target.sessionUuid
  })
}

</script>

<template>
  <main v-show="!workbench.workAreaCollapsed" class="work-area">
    <section v-if="targetNeedsWorkspace && selectedTarget" class="selected-host-preview">
      <div class="preview-icon"><el-icon :size="24"><Monitor /></el-icon></div>
      <div class="preview-kicker">{{ $t('当前目标主机') }}</div>
      <h1>{{ selectedTarget.hostName || selectedTarget.hostname }}</h1>
      <code>{{ selectedTarget.hostname || '—' }}</code>
      <div class="preview-status">
        <span class="preview-status-dot" :class="`status-${selectedTarget.status || 'UNKNOWN'}`" />
        {{ $t(selectedTarget.status || 'UNKNOWN') }}
      </div>
      <button v-if="!selectedTargetUnavailable && selectedHostCanOpenWorkspace" type="button" class="preview-open" @click="openSelectedHost">{{ $t('打开工作区') }} <el-icon><ArrowRight /></el-icon></button>
      <p v-if="selectedTargetUnavailable">{{ $t('主机不可用。请右键主机进行连接测试、编辑或删除。') }}</p>
      <p v-else>{{ $t('单击主机以切换目标，双击主机可直接打开工作区。') }}</p>
    </section>
    <template v-else v-for="workspace in workbench.workspaces" :key="workspace.id">
      <section v-show="workbench.activeWorkspaceId === workspace.id" :class="['workspace-surface', { active: workbench.activeWorkspaceId === workspace.id }]" :aria-label="workspace.title">
        <div
          v-if="workspace.splitPageIds && splitPageModels.length === 2"
          class="split-layout"
          :class="`split-${workspace.splitDirection}`"
          :style="workspace.splitDirection === 'vertical'
            ? { gridTemplateColumns: `${workspace.splitRatio}fr ${1 - workspace.splitRatio}fr` }
            : { gridTemplateRows: `${workspace.splitRatio}fr ${1 - workspace.splitRatio}fr` }"
        >
          <section v-for="page in splitPageModels" :key="page.id" class="split-pane">
            <component
              v-if="visitedPageIds.has(page.id)"
              :is="components[page.kind]"
              v-bind="pageProps(page)"
              @closed="workbench.closePage(page.id)"
            />
          </section>
        </div>
        <template v-else v-for="page in workspace.pages" :key="page.id">
          <div v-show="workspace.activePageId === page.id" :class="['page-surface', { active: workspace.activePageId === page.id }]">
            <component
              v-if="visitedPageIds.has(page.id)"
              :is="components[page.kind]"
              v-bind="pageProps(page)"
              @closed="workbench.closePage(page.id)"
            />
          </div>
        </template>
        <div v-if="workspace.type === 'host' && workspace.pages.length === 0" class="workspace-empty">
          <div class="workspace-empty-title">{{ $t('选择一个工作视图') }}</div>
          <p class="workspace-empty-hint">{{ $t('请从左侧主机导航中选择要打开的功能。') }}</p>
        </div>
      </section>
    </template>
    <div v-if="!activePage" class="work-area-empty">{{ $t('当前没有可显示的工作视图') }}</div>
  </main>
</template>

<style scoped>
.work-area { position: relative; width: 100%; height: 100%; min-width: 0; min-height: 0; overflow: hidden; background: var(--content-surface); }
.workspace-surface { position: absolute; inset: 0; display: flex; flex-direction: column; min-width: 0; min-height: 0; overflow: hidden; }
.workspace-surface.active { animation: hawk-fade-up var(--motion-base) var(--ease-enter) both; }
.page-surface { flex: 1; min-width: 0; min-height: 0; overflow: hidden; background: var(--surface-1); }
.page-surface.active { animation: hawk-soft-reveal var(--motion-base) var(--ease-enter) both; }
.split-layout { position: absolute; inset: 0; display: grid; gap: 1px; padding: 1px; background: var(--border); }
.split-pane { min-width: 0; min-height: 0; overflow: hidden; background: var(--surface-1); }
.selected-host-preview { display: flex; flex-direction: column; align-items: center; justify-content: center; width: min(460px, calc(100% - 40px)); height: 100%; margin: 0 auto; color: var(--text-muted); text-align: center; }
.preview-icon { display: grid; place-items: center; width: 56px; height: 56px; margin-bottom: var(--space-5); border: 1px solid var(--border-light); border-radius: var(--radius-xl); background: var(--surface-2); color: var(--text-muted); box-shadow: inset 0 1px 0 var(--glass-highlight), var(--shadow-1); }
.selected-host-preview { animation: hawk-fade-up var(--motion-slow) var(--ease-enter) both; }
.preview-kicker { color: var(--text-faint); font-size: var(--font-size-xs); font-weight: 650; letter-spacing: .05em; }
.selected-host-preview h1 { margin: var(--space-2) 0 var(--space-1); color: var(--text-primary); font-size: var(--font-size-2xl); font-weight: 650; letter-spacing: -.025em; }
.selected-host-preview code { color: var(--text-muted); font: var(--font-size-sm) var(--font-mono); }
.preview-status { display: flex; align-items: center; gap: 8px; margin-top: var(--space-4); color: var(--text-muted); font-size: var(--font-size-sm); }
.preview-status-dot { width: 7px; height: 7px; border-radius: var(--radius-pill); background: var(--text-faint); }
.preview-status-dot.status-ONLINE { background: var(--success); }
.preview-status-dot.status-OFFLINE, .preview-status-dot.status-DEAD { background: var(--danger); }
.preview-open { display: inline-flex; align-items: center; gap: 8px; height: var(--control-h); margin-top: var(--space-6); padding: 0 15px; border: 1px solid var(--brand); border-radius: var(--radius-sm); background: var(--brand); color: var(--text-on-brand); cursor: pointer; font: inherit; font-size: var(--font-size-sm); font-weight: 620; transition: background var(--motion-fast) var(--ease-standard), box-shadow var(--motion-fast) var(--ease-standard), transform var(--motion-fast) var(--ease-standard); box-shadow: 0 2px 5px color-mix(in srgb, var(--brand) 18%, transparent); }
.preview-open:hover { border-color: var(--brand-hover); background: var(--brand-hover); box-shadow: 0 4px 11px color-mix(in srgb, var(--brand) 22%, transparent); transform: translateY(-1px); }
.selected-host-preview p { max-width: 360px; margin: var(--space-4) 0 0; color: var(--text-faint); font-size: var(--font-size-xs); line-height: var(--line-height-relaxed); }
.workspace-empty, .work-area-empty { display: flex; flex-direction: column; align-items: center; justify-content: center; gap: var(--space-4); height: 100%; color: var(--text-muted); }
.workspace-empty-title { color: var(--text-primary); font-size: var(--font-size-lg); font-weight: 620; }
.workspace-empty-hint { margin: -8px 0 0; color: var(--text-faint); font-size: var(--font-size-sm); }
</style>
