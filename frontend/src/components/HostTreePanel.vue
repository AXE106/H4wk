<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { listActiveSessions } from '@/api/session'
import { listGroups, pageHosts } from '@/api/host'
import { useWorkbenchStore } from '@/stores/workbench'
import { useUserStore } from '@/stores/user'
import { HOST_OPERATION_ACTIONS, type HostOperationAction } from '@/config/pages'
import type { PageAvailability } from '@/stores/workbench'
import type { GroupView, HostView } from '@/types'
import { t } from '@/i18n'

const emit = defineEmits<{
  'add-host': [groupId?: number | null]
  command: [key: string, host: HostView, sessionUuid: string | null]
  'select-host': [host: HostView, sessionUuid: string | null]
  'open-host': [host: HostView, sessionUuid: string | null]
}>()

const workbench = useWorkbenchStore()
const userStore = useUserStore()
const hosts = computed(() => Object.values(workbench.hostsById))
const groups = ref<GroupView[]>([])
const keyword = ref('')
const loading = ref(false)
let refreshTimer: number | undefined
let loadSequence = 0
const expanded = reactive<Record<string, boolean>>({ 'g:favorites': true, 'g:recent': true, 'g:none': true })
const context = reactive({ visible: false, x: 0, y: 0, host: null as HostView | null })
const activeTarget = computed(() => workbench.activeTarget)
const activePageKind = computed(() => {
  const page = workbench.pages.find(item => item.id === workbench.activePage)
  return page?.kind || ''
})
interface SidebarHostAction extends HostOperationAction {
  availability: PageAvailability
}

const sidebarActions = computed<SidebarHostAction[]>(() => {
  const target = activeTarget.value
  if (!target) return []
  return HOST_OPERATION_ACTIONS
    .filter(action => action.surfaces.includes('sidebar'))
    .map(action => ({
      ...action,
      availability: workbench.getHostActionAvailability(action, target.hostId)
    }))
    // Permission-hidden actions disappear. A missing SSH session stays visible
    // and routes to session management; an unavailable host is visible but inert.
    .filter(action => action.availability !== 'forbidden' && action.availability !== 'host-required')
})

function openHostAction(key: string): void {
  const target = activeTarget.value
  const action = HOST_OPERATION_ACTIONS.find(item => item.key === key)
  const host = target ? workbench.hostsById[target.hostId] : null
  if (!target || !host || !action || !action.surfaces.includes('sidebar')) return
  // This component emits intent only. ConsoleLayout is the single authority
  // that validates host/session availability immediately before navigation.
  emit('command', key, host, target.sessionUuid)
}

interface TreeNode {
  key: string
  id: number | null
  name: string
  color: string
  hosts: HostView[]
  virtual?: boolean
}

const tree = computed<TreeNode[]>(() => {
  const q = keyword.value.trim().toLowerCase()
  const filtered = hosts.value.filter(host => {
    if (workbench.hostStatusFilter === 'ONLINE' && host.status !== 'ONLINE') return false
    if (workbench.hostStatusFilter === 'OFFLINE' && !workbench.isHostOffline(host.id)) return false
    if (workbench.hostStatusFilter === 'UNKNOWN' && host.status !== 'UNKNOWN') return false
    if (!q) return true
    return [host.name, host.hostname, host.username, host.tags, host.groupName]
      .some(value => (value || '').toLowerCase().includes(q))
  })
  const byId = new Map(filtered.map(host => [host.id, host]))
  const nodes: TreeNode[] = []
  const favorites = workbench.favoriteHostIds.map(id => byId.get(id)).filter((host): host is HostView => Boolean(host))
  const recent = workbench.recentHostIds.map(id => byId.get(id)).filter((host): host is HostView => Boolean(host))
  if (favorites.length) nodes.push({ key: 'g:favorites', id: null, name: t('收藏'), color: 'var(--warning)', hosts: favorites, virtual: true })
  if (recent.length) nodes.push({ key: 'g:recent', id: null, name: t('最近连接'), color: 'var(--brand)', hosts: recent, virtual: true })
  nodes.push(...groups.value.map(group => ({
    key: `g:${group.id}`,
    id: group.id,
    name: group.name,
    color: group.color || 'var(--brand)',
    hosts: filtered.filter(host => host.groupId === group.id)
  })))
  nodes.push({
    key: 'g:none',
    id: null,
    name: t('未分组'),
    color: 'var(--text-faint)',
    hosts: filtered.filter(host => host.groupId === null)
  })
  return nodes
})

async function loadData(): Promise<void> {
  const sequence = ++loadSequence
  loading.value = true
  try {
    const [page, groupList, active] = await Promise.all([
      pageHosts({ page: 0, size: 500 }),
      listGroups(),
      userStore.can('session:view')
        ? listActiveSessions().catch(() => null)
        : Promise.resolve(null)
    ])
    if (sequence !== loadSequence) return
    groups.value = groupList
    // A failed session request is not an authoritative empty session list. Preserve
    // the last known session context instead of clearing it during a transient outage.
    workbench.setHostInventory(page.content, active ?? undefined)
    groupList.forEach(group => {
      if (expanded[`g:${group.id}`] === undefined) expanded[`g:${group.id}`] = true
    })
  } catch {
    // Keep the last known host directory visible when a background refresh fails.
  } finally {
    if (sequence === loadSequence) loading.value = false
  }
}

function toggleGroup(node: TreeNode): void {
  expanded[node.key] = !expanded[node.key]
}

function setStatusFilter(value: string): void {
  if (value === 'all') {
    workbench.clearHostStatusFilter()
    return
  }
  if (value === 'ONLINE' || value === 'OFFLINE' || value === 'UNKNOWN') {
    workbench.setHostStatusFilter(value)
  }
}

function isSelected(host: HostView): boolean {
  return workbench.selectedHostId === host.id
}

function isOffline(host: HostView): boolean {
  return workbench.isHostOffline(host.id)
}

function selectHost(host: HostView): void {
  const sessionUuid = workbench.getPreferredSessionUuid(host.id)
  emit('select-host', host, sessionUuid)
}

function openHost(host: HostView): void {
  // Availability is checked once by the parent dispatcher, not in both layers.
  emit('open-host', host, workbench.getPreferredSessionUuid(host.id))
}

function openContext(event: MouseEvent, host: HostView): void {
  event.preventDefault()
  context.host = host
  context.visible = true
  const width = 196
  const height = 258
  context.x = Math.min(event.clientX, window.innerWidth - width - 8)
  context.y = Math.min(event.clientY, window.innerHeight - height - 8)
}

function closeContext(): void {
  context.visible = false
  context.host = null
}

function toggleContextFavorite(): void {
  if (context.host) workbench.toggleHostFavorite(context.host.id)
  closeContext()
}

/** 主机菜单只消费统一导航注册表和 workbench 的上下文可用性判断。 */
const contextSessionUuid = computed(() => context.host ? workbench.getPreferredSessionUuid(context.host.id) : null)
const contextOffline = computed(() => {
  const host = context.host
  return !host || workbench.isHostUnavailable(host.id, contextSessionUuid.value)
})
const contextCanOpenWorkspace = computed(() => {
  const host = context.host
  return Boolean(host && HOST_OPERATION_ACTIONS.some(action =>
    action.surfaces.includes('sidebar') &&
    workbench.getHostActionAvailability(action, host.id) === 'available'
  ))
})
const contextCanCreateSession = computed(() => Boolean(context.host && !contextOffline.value && !contextSessionUuid.value && userStore.can('session:view') && userStore.can('ssh:connect')))

function runCommand(key: string): void {
  const host = context.host
  closeContext()
  if (!host) return
  const sessionUuid = workbench.getPreferredSessionUuid(host.id)
  if (key === 'open') { emit('open-host', host, sessionUuid); return }
  emit('command', key, host, sessionUuid)
}

function onKeydown(event: KeyboardEvent): void {
  const tag = (event.target as HTMLElement | null)?.tagName
  if (tag === 'INPUT' || tag === 'TEXTAREA') return
  if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'f') {
    event.preventDefault()
    const input = document.querySelector<HTMLInputElement>('.tree-search input')
    input?.focus()
  }
}

watch(() => workbench.hostTreeVersion, () => void loadData())
onMounted(() => {
  void loadData()
  // 与后端 60 秒心跳同步刷新主机状态，断开的主机自动变灰
  refreshTimer = window.setInterval(() => void loadData(), 60000)
  document.addEventListener('click', closeContext)
  document.addEventListener('keydown', onKeydown)
})
onBeforeUnmount(() => {
  if (refreshTimer) window.clearInterval(refreshTimer)
  document.removeEventListener('click', closeContext)
  document.removeEventListener('keydown', onKeydown)
})
</script>

<template>
  <aside class="host-tree">
    <section v-if="activeTarget && sidebarActions.length" class="active-host-navigation">
      <header class="active-host-heading">
        <div class="active-host-copy">
          <span class="active-host-eyebrow">{{ $t('当前主机') }}</span>
          <strong>{{ activeTarget.hostName || activeTarget.hostname }}</strong>
        </div>
        <span class="active-host-status" :class="`status-${activeTarget.status || 'UNKNOWN'}`">
          <i />{{ $t(activeTarget.status || 'UNKNOWN') }}
        </span>
      </header>
      <nav class="host-navigation" :aria-label="$t('主机运维')">
        <button
          v-for="action in sidebarActions"
          :key="action.key"
          type="button"
          class="host-navigation-link"
          :class="{ active: activePageKind === action.pageKind, unavailable: action.availability === 'host-unavailable' }"
          :aria-current="activePageKind === action.pageKind ? 'page' : undefined"
          :disabled="action.availability === 'host-unavailable'"
          :title="action.availability === 'session-required' ? $t('需要先建立 SSH 会话') : action.availability === 'host-unavailable' ? $t('主机不可用') : undefined"
          @click="openHostAction(action.key)"
        >
          <el-icon :size="15"><component :is="action.icon" /></el-icon>
          <span>{{ $t(action.title) }}</span>
          <el-icon v-if="activePageKind === action.pageKind" class="host-navigation-current" :size="12"><Check /></el-icon>
        </button>
      </nav>
    </section>

    <div class="tree-head">
      <span class="tree-title">{{ $t('主机') }}</span>
      <el-dropdown trigger="click" @command="setStatusFilter">
        <button type="button" class="filter-trigger" :class="{ active: workbench.hostStatusFilter }" :aria-label="$t('状态筛选')">
          <el-icon :size="13"><Filter /></el-icon>
        </button>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item command="all">{{ $t('全部状态') }}</el-dropdown-item>
            <el-dropdown-item command="ONLINE">{{ $t('在线') }}</el-dropdown-item>
            <el-dropdown-item command="OFFLINE">{{ $t('离线') }}</el-dropdown-item>
            <el-dropdown-item command="UNKNOWN">{{ $t('未知') }}</el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
    </div>

    <div class="tree-search">
      <el-input v-model="keyword" size="small" :placeholder="$t('搜索名称 / IP（Ctrl+F）')" clearable>
        <template #prefix><el-icon><Search /></el-icon></template>
      </el-input>
    </div>

    <div v-loading="loading" class="tree-body">
      <div v-for="node in tree" :key="node.key" class="tree-group">
        <button type="button" class="group-row" :aria-expanded="Boolean(expanded[node.key])" @click="toggleGroup(node)" @contextmenu.prevent="!node.virtual && userStore.can('host:edit') && emit('add-host', node.id)">
          <el-icon :size="12" class="group-arrow">
            <component :is="expanded[node.key] ? 'ArrowDown' : 'ArrowRight'" />
          </el-icon>
          <span class="group-dot" :style="{ background: node.color }" />
          <span class="group-name">{{ node.name }}</span>
          <span class="group-count">{{ node.hosts.length }}</span>
          <el-icon v-if="userStore.can('host:edit') && !node.virtual" class="group-add" :size="12" @click.stop="emit('add-host', node.id)"><Plus /></el-icon>
        </button>

        <div v-show="expanded[node.key]" class="group-hosts">
          <div
            v-for="host in node.hosts"
            :key="host.id"
            class="host-row"
            role="button"
            tabindex="0"
            :class="{ selected: isSelected(host), offline: isOffline(host) }"
            :aria-label="`${host.name}, ${$t(host.status)}, ${host.hostname}`"
            :title="`${host.name}\n${host.hostname}:${host.port}\n${host.osType || $t('系统未知')} · ${$t('状态')}: ${host.status}`"
            @click="selectHost(host)"
            @dblclick.stop="openHost(host)"
            @keydown.enter.stop="openHost(host)"
            @keydown.space.prevent.stop="selectHost(host)"
            @contextmenu="openContext($event, host)"
          >
            <span class="host-status" :class="`status-${host.status}`" aria-hidden="true" />
            <span class="host-name">{{ host.name }}</span>
            <el-icon v-if="isOffline(host)" class="host-offline-indicator" :aria-label="$t('离线')"><WarningFilled /></el-icon>
            <button
              type="button"
              class="favorite-toggle"
              :class="{ active: workbench.favoriteHostIds.includes(host.id) }"
              :aria-label="workbench.favoriteHostIds.includes(host.id) ? $t('取消收藏') : $t('添加到收藏')"
              @click.stop="workbench.toggleHostFavorite(host.id)"
            >
              <el-icon :size="12"><component :is="workbench.favoriteHostIds.includes(host.id) ? 'StarFilled' : 'Star'" /></el-icon>
            </button>
          </div>
          <div v-if="!node.hosts.length" class="group-empty">{{ $t('无主机') }}</div>
        </div>
      </div>
    </div>

    <Teleport to="body">
      <div
        v-if="context.visible"
        class="tree-context"
        :style="{ left: context.x + 'px', top: context.y + 'px' }"
        @click.stop
      >
        <div class="context-title">{{ context.host?.name }}</div>
        <div v-if="contextOffline" class="context-offline">{{ $t('主机当前不可用') }}</div>
        <button type="button" @click="toggleContextFavorite"><el-icon><StarFilled v-if="context.host && workbench.favoriteHostIds.includes(context.host.id)" /><Star v-else /></el-icon>{{ context.host && workbench.favoriteHostIds.includes(context.host.id) ? $t('取消收藏') : $t('添加到收藏') }}</button>
        <div class="context-divider" />
        <template v-if="contextOffline">
          <button v-if="userStore.can('ssh:connect') && userStore.can('credential:view')" type="button" @click="runCommand('test-connection')"><el-icon><Connection /></el-icon>{{ $t('测试连接') }}</button>
        </template>
        <template v-else>
          <button v-if="contextCanOpenWorkspace" type="button" @click="runCommand('open')"><el-icon><Monitor /></el-icon>{{ $t('打开工作区') }}</button>
          <button v-if="contextCanCreateSession" type="button" @click="runCommand('new-session')"><el-icon><Connection /></el-icon>{{ $t('新建 SSH 会话') }}</button>
          <button v-if="userStore.can('ssh:connect') && userStore.can('credential:view')" type="button" @click="runCommand('test-connection')"><el-icon><Connection /></el-icon>{{ $t('测试连接') }}</button>
        </template>
        <div class="context-divider" />
        <button v-if="userStore.can('host:edit')" type="button" @click="runCommand('edit')"><el-icon><EditPen /></el-icon>{{ $t('编辑主机') }}</button>
        <button v-if="userStore.can('host:delete')" type="button" class="danger" @click="runCommand('delete')"><el-icon><Delete /></el-icon>{{ $t('删除主机') }}</button>
      </div>
    </Teleport>
  </aside>
</template>

<style scoped>
.host-tree {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-height: 0;
  height: auto;
  background: var(--surface-sidebar);
}
.active-host-navigation {
  flex: none;
  padding: var(--space-3) var(--space-3) var(--space-2);
  border-bottom: var(--divider);
  background: var(--surface-sidebar);
}
.active-host-heading { display: flex; align-items: center; justify-content: space-between; gap: var(--space-2); padding: 0 var(--space-1) var(--space-3); }
.active-host-copy { display: flex; flex-direction: column; min-width: 0; gap: 3px; }
.active-host-eyebrow { color: var(--text-faint); font-size: var(--font-size-2xs); font-weight: 650; letter-spacing: .06em; text-transform: uppercase; }
.active-host-copy strong { overflow: hidden; color: var(--text-primary); font-size: var(--font-size-sm); font-weight: 650; text-overflow: ellipsis; white-space: nowrap; }
.active-host-status { display: inline-flex; flex: none; align-items: center; gap: 6px; color: var(--text-muted); font-size: var(--font-size-xs); }
.active-host-status i { width: 6px; height: 6px; border-radius: var(--radius-pill); background: var(--text-faint); }
.active-host-status.status-ONLINE i, .active-host-status.status-ACTIVE i { background: var(--success); }
.active-host-status.status-OFFLINE i, .active-host-status.status-DEAD i, .active-host-status.status-TERMINATED i { background: var(--danger); }
.host-navigation { display: flex; flex-direction: column; gap: 3px; }
.host-navigation-link {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  width: 100%;
  min-height: 34px;
  padding: 0 10px;
  border: 1px solid transparent;
  border-radius: var(--radius-md);
  background: transparent;
  color: var(--text-muted);
  cursor: pointer;
  font: inherit;
  font-size: var(--font-size-sm);
  text-align: left;
  transition: background var(--motion-fast) var(--ease-standard), color var(--motion-fast) var(--ease-standard);
}
.host-navigation-link:hover:not(:disabled) { background: var(--surface-hover); color: var(--text-primary); }
.host-navigation-link:disabled { opacity: .42; cursor: not-allowed; }
.host-navigation-link.active { border-color: color-mix(in srgb, var(--brand) 12%, transparent); background: var(--brand-soft); color: var(--brand); font-weight: 620; }
.host-navigation-link span { flex: 1; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.host-navigation-current { margin-left: auto; opacity: .85; }
.tree-head {
  display: flex;
  flex: none;
  align-items: center;
  justify-content: space-between;
  height: 44px;
  padding: 0 var(--space-4);
  border-bottom: var(--divider);
  background: var(--surface-sidebar);
}
.tree-title { color: var(--text-regular); font-size: var(--font-size-sm); font-weight: 620; white-space: nowrap; }
.filter-trigger {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  padding: 0;
  border: 1px solid transparent;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-muted);
  cursor: pointer;
}
.filter-trigger:hover, .filter-trigger.active { border-color: var(--border-light); background: var(--surface-hover); color: var(--brand); }
.tree-search { flex: none; padding: var(--space-3) var(--space-3) var(--space-2); }
.tree-body { flex: 1; min-height: 0; overflow-y: auto; padding: 0 var(--space-2) var(--space-3); }
.tree-group { margin-bottom: 3px; }
.group-row {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  width: 100%;
  height: 34px;
  padding: 0 9px;
  border: 0;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-muted);
  cursor: pointer;
  font: inherit;
  font-size: var(--font-size-xs);
  font-weight: 650;
  text-align: left;
}
.group-row:hover, .group-row:focus-visible { background: var(--surface-hover); color: var(--text-primary); }
.group-row:hover .group-arrow { color: var(--brand); }
.group-arrow { flex: none; color: var(--text-faint); transition: color var(--motion-fast) var(--ease-standard), transform var(--motion-base) var(--ease-enter); }
.group-row[aria-expanded="true"] .group-arrow { transform: rotate(0deg); }
.group-row[aria-expanded="false"] .group-arrow { transform: translateX(-1px); }
.group-dot { width: 7px; height: 7px; flex: none; border-radius: var(--radius-pill); }
.group-name { flex: 1; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.group-count { opacity: 0; color: var(--text-faint); font: 10px var(--font-mono); transition: opacity var(--motion-fast) var(--ease-standard); }
.group-row:hover .group-count, .group-row:focus-visible .group-count, .group-row[aria-expanded="true"] .group-count { opacity: 1; }
.group-add { opacity: 0; }
.group-row:hover .group-add, .group-row:focus-visible .group-add { opacity: 1; }
.group-hosts { padding-left: 12px; }
.host-row {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  height: 36px;
  padding: 0 9px;
  border-radius: var(--radius-sm);
  color: var(--text-regular);
  cursor: pointer;
  font-size: var(--font-size-sm);
  user-select: none;
  transition: background var(--motion-fast) var(--ease-standard), color var(--motion-fast) var(--ease-standard), transform var(--motion-fast) var(--ease-standard), box-shadow var(--motion-fast) var(--ease-standard);
}
.host-row:hover { background: var(--surface-hover); transform: translateX(1px); }
.host-row.selected { background: var(--surface-selected); color: var(--text-primary); box-shadow: inset 2px 0 0 var(--brand); }
.host-row.selected:hover { transform: none; }
.host-row.selected .favorite-toggle { opacity: 1; }
.host-row.offline .host-name { color: var(--text-faint); }
.host-offline-indicator { flex: none; color: var(--warning); font-size: var(--font-size-xs); }
.host-status { width: 7px; height: 7px; flex: none; border-radius: var(--radius-pill); background: var(--text-faint); }
.host-status.status-ONLINE, .host-status.status-ACTIVE { background: var(--success); box-shadow: 0 0 0 3px var(--success-soft); }
.host-status.status-OFFLINE, .host-status.status-DEAD, .host-status.status-TERMINATED { background: var(--danger); box-shadow: 0 0 0 3px var(--danger-soft); }
.host-status.status-CONNECTING { background: var(--brand); box-shadow: 0 0 0 3px var(--brand-soft); animation: hawk-status-pulse 1.8s ease-in-out infinite; }
.host-status.status-UNKNOWN { background: var(--text-faint); }
.host-name { flex: 1; min-width: 0; overflow: hidden; font-weight: 520; text-overflow: ellipsis; white-space: nowrap; }
.favorite-toggle {
  display: inline-flex;
  flex: none;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  padding: 0;
  border: 0;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-faint);
  cursor: pointer;
  opacity: 0;
  transition: opacity var(--motion-fast) var(--ease-standard), background var(--motion-fast) var(--ease-standard), color var(--motion-fast) var(--ease-standard), transform var(--motion-fast) var(--ease-standard);
}
.host-row:hover .favorite-toggle, .host-row:focus-visible .favorite-toggle, .favorite-toggle.active { opacity: 1; }
.favorite-toggle:hover, .favorite-toggle.active { background: var(--warning-soft); color: var(--warning); transform: scale(1.06); }
.group-empty { padding: var(--space-1) var(--space-2) var(--space-2) 20px; color: var(--text-faint); font-size: var(--font-size-xs); }
.tree-context {
  position: fixed;
  z-index: var(--z-popover);
  width: 196px;
  padding: 6px;
  border: 1px solid var(--glass-border);
  border-radius: var(--radius-lg);
  background: var(--glass-overlay);
  -webkit-backdrop-filter: var(--glass-blur);
  backdrop-filter: var(--glass-blur);
  box-shadow: var(--glass-shadow);
  animation: hawk-fade-up var(--motion-fast) var(--ease-enter) both;
  transform-origin: top left;
}
.context-title { overflow: hidden; margin-bottom: 4px; padding: 6px 9px 8px; border-bottom: var(--divider); color: var(--text-muted); font-size: var(--font-size-xs); text-overflow: ellipsis; white-space: nowrap; }
.tree-context button {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  width: 100%;
  height: 32px;
  padding: 0 9px;
  border: 0;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-regular);
  cursor: pointer;
  font: inherit;
  font-size: var(--font-size-sm);
  text-align: left;
}
.tree-context button:hover:not(:disabled) { background: var(--surface-hover); color: var(--text-primary); }
.tree-context button:disabled { color: var(--text-faint); opacity: .5; cursor: not-allowed; }
.tree-context button.danger { color: var(--danger); }
.context-offline { padding: 4px 9px 7px; color: var(--warning); font-size: var(--font-size-xs); }
.context-divider { height: 1px; margin: 5px 6px; background: var(--border-light); }
</style>
