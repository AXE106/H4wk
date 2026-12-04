import { computed, ref, watch } from 'vue'
import { defineStore } from 'pinia'
import { useUserStore } from '@/stores/user'
import { PAGE_META, PAGE_PERMISSION, PAGE_DEFINITIONS, HOST_OPERATION_PAGES, GLOBAL_MANAGEMENT_PAGES, type HostOperationAction, type PageKind } from '@/config/pages'
import type { HostView, SessionView } from '@/types'
import { t } from '@/i18n'

export type { PageKind } from '@/config/pages'

export type PanelKind = 'sessions' | 'terminal' | 'monitor' | 'process' | 'files' | 'modules' | 'tasks' | 'alerts'

export interface PageTab {
  id: string
  kind: PageKind
  title: string
  icon: string
  hostId: number | null
  sessionUuid: string | null
  closable: boolean
}

type PageOpenOptions = Partial<PageTab> & { hostName?: string | null }
export type PageAvailability = 'available' | 'forbidden' | 'host-required' | 'host-unavailable' | 'session-required'

export interface WorkbenchWorkspace {
  id: string
  type: 'home' | 'console' | 'host'
  title: string
  icon: string
  hostId: number | null
  pages: PageTab[]
  activePageId: string
  splitPageIds: [string, string] | null
  splitDirection: 'vertical' | 'horizontal'
  splitRatio: number
  closable: boolean
}

export interface WorkbenchTarget {
  hostId: number
  hostName: string | null
  hostname: string | null
  sessionUuid: string | null
  status: string | null
}

interface HostContextSnapshot {
  hostName: string | null
  hostname: string | null
  status: string | null
}

type HostContextInput = {
  id: number
  name?: string | null
  hostname?: string | null
  status?: string | null
  port?: number
}
type HostWorkspaceInput = HostContextInput & { name: string; sessionUuid?: string | null }

const STORAGE_KEY = 'hawk_ops_workbench_v2'
const FAVORITES_KEY = 'hawk_ops_favorite_hosts'
const RECENTS_KEY = 'hawk_ops_recent_hosts'
const HOME_WORKSPACE_ID = 'workspace:home'
const CONSOLE_WORKSPACE_ID = 'workspace:console'
const HOST_BOUND_PAGES: PageKind[] = HOST_OPERATION_PAGES
const HOST_WORKSPACE_ENTRY_PAGES: PageKind[] = ['monitor', 'files', 'process', 'modules']
const SINGLETON_PAGES: PageKind[] = GLOBAL_MANAGEMENT_PAGES

function readHostIds(key: string, limit = 500): number[] {
  try {
    const value = JSON.parse(localStorage.getItem(key) || '[]')
    return Array.isArray(value)
      ? [...new Set(value.map(Number).filter(id => Number.isInteger(id) && id > 0))].slice(0, limit)
      : []
  } catch {
    return []
  }
}

function writeHostIds(key: string, ids: number[]): void {
  try { localStorage.setItem(key, JSON.stringify(ids)) } catch { /* ignore storage failures */ }
}

const homePage = (): PageTab => ({
  id: 'workbench:home',
  kind: 'workbench',
  title: PAGE_META.workbench.title,
  icon: PAGE_META.workbench.icon,
  hostId: null,
  sessionUuid: null,
  closable: false
})

function homeWorkspace(): WorkbenchWorkspace {
  const page = homePage()
  return {
    id: HOME_WORKSPACE_ID,
    type: 'home',
    title: 'Workspace',
    icon: 'House',
    hostId: null,
    pages: [page],
    activePageId: page.id,
    splitPageIds: null,
    splitDirection: 'vertical',
    splitRatio: 0.5,
    closable: false
  }
}

function readSavedWorkspaces(): { workspaces: WorkbenchWorkspace[]; activeWorkspaceId: string } | null {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw) as { workspaces?: unknown; activeWorkspaceId?: unknown }
    if (!Array.isArray(parsed.workspaces)) return null

    const kinds = new Set(Object.keys(PAGE_META))
    const workspaces = (parsed.workspaces as WorkbenchWorkspace[])
      .filter(item => item && typeof item.id === 'string' && ['home', 'console', 'host'].includes(item.type))
      .map(item => {
        const pages = Array.isArray(item.pages)
          ? item.pages
            .filter(page => page && kinds.has(page.kind) && page.kind !== 'terminal')
            .map(page => {
              const normalizedPage = { ...page } as PageTab & { hostName?: string | null }
              // Host names are derived from the central host directory, not copied into every tab.
              delete normalizedPage.hostName
              return item.type === 'home' && page.kind === 'dashboard' ? homePage() : normalizedPage
            })
          : []
        const splitIds = Array.isArray(item.splitPageIds)
          ? item.splitPageIds.filter(id => typeof id === 'string' && pages.some(page => page.id === id))
          : []
        const workspaceState = { ...item } as WorkbenchWorkspace & {
          hostName?: string | null; hostname?: string | null; status?: string | null; sessionUuid?: string | null
        }
        // Drop duplicated host/session fields written by earlier versions.
        delete workspaceState.hostName
        delete workspaceState.hostname
        delete workspaceState.status
        delete workspaceState.sessionUuid
        return {
          ...workspaceState,
          pages,
          splitPageIds: splitIds.length === 2 ? [splitIds[0], splitIds[1]] as [string, string] : null,
          splitDirection: item.splitDirection === 'horizontal' ? 'horizontal' : 'vertical',
          splitRatio: Number.isFinite(Number(item.splitRatio)) ? Math.min(0.8, Math.max(0.2, Number(item.splitRatio))) : 0.5
        }
      })
      .filter(item => item.type === 'home' || item.pages.length > 0)

    let home = workspaces.find(item => item.id === HOME_WORKSPACE_ID)
    if (!home) {
      home = homeWorkspace()
      workspaces.unshift(home)
    }
    // The browser session may have ended while a terminal tab was saved. Restore to a safe, non-terminal page.
    for (const workspace of workspaces) {
      if (!workspace.pages.some(page => page.id === workspace.activePageId)) {
        workspace.activePageId = workspace.pages[0]?.id || ''
      }
    }
    const activeId = typeof parsed.activeWorkspaceId === 'string' && workspaces.some(item => item.id === parsed.activeWorkspaceId)
      ? parsed.activeWorkspaceId
      : HOME_WORKSPACE_ID
    return { workspaces, activeWorkspaceId: activeId }
  } catch {
    return null
  }
}

function makeHostEntry(hostId: number, hostName: string, kind: PageKind): PageTab {
  const meta = PAGE_META[kind]
  const key = kind === 'monitor' ? 'overview' : hostId
  return {
    id: `${kind}:${hostId}:${key}`,
    kind,
    title: `${meta.title} · ${hostName}`,
    icon: meta.icon,
    hostId,
    sessionUuid: null,
    closable: true
  }
}

/**
 * 工作区分为 Home、全局 Console 和按主机隔离的 Host Workspace。
 * 全局 Console 承载跨主机管理页；Host Workspace 只承载终端、监控、文件等单机运维页。
 * 持久化只保存布局元数据，不保存凭据、令牌或活动 SSH 终端会话。
 */
export const useWorkbenchStore = defineStore('workbench', () => {
  const saved = readSavedWorkspaces()
  const workspaces = ref<WorkbenchWorkspace[]>(saved?.workspaces || [homeWorkspace()])
  const activeWorkspaceId = ref(saved?.activeWorkspaceId || HOME_WORKSPACE_ID)

  // Host context has one owner: selectedHostId + selectedSessionUuid.
  // Host records and active sessions are normalized here so views never maintain
  // their own competing copies of the currently selected host.
  const hostsById = ref<Record<number, HostView>>({})
  const hostContextById = ref<Record<number, HostContextSnapshot>>({})
  const sessionsByHostId = ref<Record<number, SessionView[]>>({})
  // Distinguishes 'no sessions' from 'session inventory has not loaded / failed'.
  const sessionsKnown = ref(false)
  const selectedHostId = ref<number | null>(null)
  const selectedSessionUuid = ref<string | null>(null)

  const target = computed<WorkbenchTarget | null>(() => {
    const hostId = selectedHostId.value
    if (hostId === null) return null
    const host = hostsById.value[hostId]
    const snapshot = hostContextById.value[hostId]
    if (!host && !snapshot) return null
    return {
      hostId,
      hostName: host?.name ?? snapshot?.hostName ?? null,
      hostname: host?.hostname ?? snapshot?.hostname ?? null,
      status: host?.status ?? snapshot?.status ?? null,
      sessionUuid: selectedSessionUuid.value
    }
  })
  const selectedHostDetails = computed<HostView | null>(() =>
    selectedHostId.value === null ? null : hostsById.value[selectedHostId.value] || null
  )
  const quickConnectRequested = ref(false)
  const quickConnectGroupId = ref<number | null>(null)
  const favoriteHostIds = ref<number[]>(readHostIds(FAVORITES_KEY))
  const recentHostIds = ref<number[]>(readHostIds(RECENTS_KEY, 12))

  const activeWorkspace = computed(() =>
    workspaces.value.find(workspace => workspace.id === activeWorkspaceId.value) || workspaces.value[0] || null
  )
  // A selected host is not automatically the host whose workspace is on screen.
  // Keep this alignment rule centralized for toolbar actions and the work-area preview.
  const activeWorkspaceHostId = computed(() =>
    activeWorkspace.value?.type === 'host' ? activeWorkspace.value.hostId : null
  )
  const targetWorkspaceActive = computed(() => {
    const currentTarget = target.value
    return currentTarget !== null && activeWorkspaceHostId.value === currentTarget.hostId
  })
  // `target` is the user's remembered host selection. `activeTarget` is the host
  // whose workspace is actually on screen. Global pages must never inherit an
  // operational host context merely because a host was selected earlier.
  const activeTarget = computed<WorkbenchTarget | null>(() => targetWorkspaceActive.value ? target.value : null)
  const activeHostDetails = computed<HostView | null>(() => targetWorkspaceActive.value ? selectedHostDetails.value : null)
  // Compatibility accessors keep existing views focused on the active workspace.
  const pages = computed(() => activeWorkspace.value?.pages || [])
  const activePage = computed({
    get: () => activeWorkspace.value?.activePageId || '',
    set: (id: string) => {
      const workspace = activeWorkspace.value
      if (workspace?.pages.some(page => page.id === id)) workspace.activePageId = id
    }
  })

  const navigationMode = ref<'hosts' | 'management'>(activeWorkspace.value?.type === 'console' ? 'management' : 'hosts')
  const hostTreeVersion = ref(0)
  const treeVisible = ref(true)
  const inspectorVisible = ref(false)
  const processSubView = ref<'process' | 'service'>('process')
  const workAreaCollapsed = ref(false)
  const dockCollapsed = ref(true)
  const dockHidden = ref(false)
  const dockTab = ref<'tasks' | 'events'>('tasks')
  const hostStatusFilter = ref<string | null>(null)
  const sessionCreateRequested = ref(false)
  const hasTarget = computed(() => selectedHostId.value !== null)

  function upsertHost(host: HostView): void {
    hostsById.value[host.id] = host
    hostContextById.value[host.id] = {
      hostName: host.name,
      hostname: host.hostname,
      status: host.status
    }
    updateWorkspaceHostMetadata(host)
  }

  function updateWorkspaceHostMetadata(host: HostView): void {
    const workspace = workspaces.value.find(item => item.type === 'host' && item.hostId === host.id)
    if (!workspace) return
    workspace.title = host.name
    for (const page of workspace.pages) {
      if (page.hostId !== host.id) continue
      page.title = page.kind === 'terminal' && page.sessionUuid
        ? `${PAGE_META.terminal.title} · ${host.name} · ${page.sessionUuid.slice(0, 6)}`
        : `${PAGE_META[page.kind].title} · ${host.name}`
    }
  }

  function selectHostContext(host: HostContextInput, sessionUuid: string | null = null): void {
    if (!Number.isInteger(host.id) || host.id <= 0) return
    // When the caller has the complete host record, hydrate the central directory too.
    if ('port' in host && typeof host.port === 'number') upsertHost(host as HostView)
    const known = hostContextById.value[host.id]
    hostContextById.value[host.id] = {
      hostName: host.name ?? known?.hostName ?? null,
      hostname: host.hostname ?? known?.hostname ?? null,
      status: host.status ?? known?.status ?? null
    }
    selectedHostId.value = host.id
    navigationMode.value = 'hosts'
    // Explicit session IDs from a just-created/reconnected session are accepted immediately;
    // an authoritative session refresh below reconciles stale IDs.
    selectedSessionUuid.value = sessionUuid

    const workspace = workspaces.value.find(item => item.type === 'host' && item.hostId === host.id)
    if (workspace && hostContextById.value[host.id].hostName) {
      workspace.title = hostContextById.value[host.id].hostName || workspace.title
    }
  }

  function updateHostRecord(host: HostView): void {
    upsertHost(host)
  }

  function groupSessions(sessions: SessionView[]): Record<number, SessionView[]> {
    const grouped: Record<number, SessionView[]> = {}
    for (const session of sessions) {
      if (session.hostId === null || !Number.isInteger(session.hostId) || session.hostId <= 0) continue
      ;(grouped[session.hostId] ||= []).push(session)
    }
    return grouped
  }

  function reconcileSelectedSession(): void {
    const hostId = selectedHostId.value
    if (hostId === null) {
      selectedSessionUuid.value = null
      return
    }
    // Until the session inventory is successfully loaded, keep a session restored from
    // an explicit user action or route. An empty index may mean 'not loaded', not 'none'.
    if (!sessionsKnown.value) return
    const sessions = sessionsByHostId.value[hostId] || []
    if (selectedSessionUuid.value && sessions.some(session => session.uuid === selectedSessionUuid.value)) return
    selectedSessionUuid.value = sessions[0]?.uuid ?? null
  }

  function setHostInventory(hosts: HostView[], sessions?: SessionView[]): void {
    const nextHosts: Record<number, HostView> = {}
    hosts.forEach(host => { nextHosts[host.id] = host })
    const currentIds = new Set(hosts.map(host => host.id))
    // Keep full records for a selected host or an open workspace when it falls
    // outside the latest page snapshot (for example, a filtered/paginated list).
    for (const [rawId, previousHost] of Object.entries(hostsById.value)) {
      const id = Number(rawId)
      const hasWorkspace = workspaces.value.some(item => item.type === 'host' && item.hostId === id)
      if (!currentIds.has(id) && (hasWorkspace || selectedHostId.value === id)) {
        nextHosts[id] = previousHost
      }
    }
    hostsById.value = nextHosts
    hosts.forEach(host => {
      hostContextById.value[host.id] = {
        hostName: host.name, hostname: host.hostname, status: host.status
      }
      updateWorkspaceHostMetadata(host)
    })

    // Hosts no longer present in the inventory are pruned unless a current selection
    // or an open workspace still needs their lightweight context snapshot.
    for (const id of Object.keys(hostContextById.value).map(Number)) {
      const hasWorkspace = workspaces.value.some(item => item.type === 'host' && item.hostId === id)
      if (!currentIds.has(id) && !hasWorkspace && selectedHostId.value !== id) {
        delete hostContextById.value[id]
      }
    }

    if (sessions) {
      sessionsByHostId.value = groupSessions(sessions)
      sessionsKnown.value = true
      reconcileSelectedSession()
    }
  }

  function setActiveSessions(sessions: SessionView[]): void {
    sessionsByHostId.value = groupSessions(sessions)
    sessionsKnown.value = true
    reconcileSelectedSession()
  }

  function getHostSessions(hostId: number): SessionView[] {
    return sessionsByHostId.value[hostId] || []
  }

  function getPreferredSessionUuid(hostId: number): string | null {
    const sessions = getHostSessions(hostId)
    if (selectedHostId.value === hostId && selectedSessionUuid.value && (!sessionsKnown.value || sessions.some(item => item.uuid === selectedSessionUuid.value))) {
      return selectedSessionUuid.value
    }
    return sessions[0]?.uuid ?? null
  }

  function getHostStatus(hostId: number): string | null {
    return hostsById.value[hostId]?.status ?? hostContextById.value[hostId]?.status ?? null
  }

  function isHostOffline(hostId: number): boolean {
    const status = String(getHostStatus(hostId) || '').toUpperCase()
    return ['OFFLINE', 'DEAD', 'TERMINATED'].includes(status)
  }

  function isHostUnavailable(hostId: number, sessionUuid?: string | null): boolean {
    if (isHostOffline(hostId)) return true
    const status = String(getHostStatus(hostId) || '').toUpperCase()
    const activeSession = sessionUuid === undefined ? getPreferredSessionUuid(hostId) : sessionUuid
    return status !== 'ONLINE' && !activeSession
  }

  function removeHost(hostId: number): void {
    delete hostsById.value[hostId]
    delete hostContextById.value[hostId]
    delete sessionsByHostId.value[hostId]
    closeHostWorkspace(hostId)
    if (selectedHostId.value === hostId) clearTarget()
    favoriteHostIds.value = favoriteHostIds.value.filter(id => id !== hostId)
    recentHostIds.value = recentHostIds.value.filter(id => id !== hostId)
    writeHostIds(FAVORITES_KEY, favoriteHostIds.value)
    writeHostIds(RECENTS_KEY, recentHostIds.value)
  }

  function clearTarget(): void {
    selectedHostId.value = null
    selectedSessionUuid.value = null
  }

  function requestQuickConnect(groupId: number | null = null): void {
    quickConnectGroupId.value = groupId
    quickConnectRequested.value = true
  }

  function consumeQuickConnectRequest(): number | null {
    const groupId = quickConnectGroupId.value
    quickConnectRequested.value = false
    quickConnectGroupId.value = null
    return groupId
  }

  function toggleHostFavorite(hostId: number): void {
    const next = new Set(favoriteHostIds.value)
    if (next.has(hostId)) next.delete(hostId)
    else next.add(hostId)
    favoriteHostIds.value = [...next]
    writeHostIds(FAVORITES_KEY, favoriteHostIds.value)
  }

  function touchRecentHost(hostId: number): void {
    recentHostIds.value = [hostId, ...recentHostIds.value.filter(id => id !== hostId)].slice(0, 12)
    writeHostIds(RECENTS_KEY, recentHostIds.value)
  }

  function syncTargetFromWorkspace(workspace: WorkbenchWorkspace | null): void {
    if (workspace?.type === 'home') {
      clearTarget()
      return
    }
    if (workspace?.type !== 'host' || workspace.hostId === null) return
    const hostId = workspace.hostId
    const host = hostsById.value[hostId]
    const snapshot = hostContextById.value[hostId]
    const preferredSession = getPreferredSessionUuid(hostId)
    selectHostContext({
      id: hostId,
      name: host?.name ?? snapshot?.hostName ?? workspace.title,
      hostname: host?.hostname ?? snapshot?.hostname ?? null,
      status: host?.status ?? snapshot?.status ?? null
    }, preferredSession)
  }

  function activateWorkspace(id: string): void {
    const workspace = workspaces.value.find(item => item.id === id)
    if (!workspace) return
    activeWorkspaceId.value = id
    navigationMode.value = workspace.type === 'console' ? 'management' : 'hosts'
    if (workspace.type !== 'host') inspectorVisible.value = false
    if (workspace.type === 'host' && workspace.hostId !== null) touchRecentHost(workspace.hostId)
    syncTargetFromWorkspace(workspace)
  }

  function setNavigationMode(mode: 'hosts' | 'management'): void {
    if (mode === 'management') {
      const workspace = ensureConsoleWorkspace()
      activateWorkspace(workspace.id)
      // A new management workspace should land on a real, permitted page rather
      // than presenting an empty canvas beneath an apparently active menu.
      if (!workspace.pages.length) {
        const firstPermittedPage = GLOBAL_MANAGEMENT_PAGES.find(kind => canOpen(kind))
        if (firstPermittedPage) openPage(firstPermittedPage)
      }
      return
    }

    // Returning to host operations restores the selected host workspace when it
    // exists; otherwise it restores the most recently opened host workspace, then
    // the home workspace. The navigation toggle therefore changes both the menu
    // and the content context instead of leaving mismatched navigation behind.
    const current = activeWorkspace.value
    if (current?.type === 'host') {
      activateWorkspace(current.id)
      return
    }

    const selectedWorkspace = selectedHostId.value === null
      ? undefined
      : workspaces.value.find(item => item.type === 'host' && item.hostId === selectedHostId.value)
    const recentWorkspace = recentHostIds.value
      .map(hostId => workspaces.value.find(item => item.type === 'host' && item.hostId === hostId))
      .find((workspace): workspace is WorkbenchWorkspace => Boolean(workspace))
      || [...workspaces.value].reverse().find(item => item.type === 'host')
    const fallback = selectedWorkspace || recentWorkspace || workspaces.value.find(item => item.type === 'home')
    activateWorkspace(fallback?.id || HOME_WORKSPACE_ID)
  }

  function ensureConsoleWorkspace(): WorkbenchWorkspace {
    let workspace = workspaces.value.find(item => item.id === CONSOLE_WORKSPACE_ID)
    if (!workspace) {
      workspace = {
        id: CONSOLE_WORKSPACE_ID,
        type: 'console',
        title: 'Console',
        icon: 'Grid',
        hostId: null,
        pages: [],
        activePageId: '',
        splitPageIds: null,
        splitDirection: 'vertical',
        splitRatio: 0.5,
        closable: true
      }
      workspaces.value.push(workspace)
    }
    return workspace
  }

  function ensureHostWorkspace(host: HostWorkspaceInput): WorkbenchWorkspace {
    if ('port' in host && typeof host.port === 'number') upsertHost(host as HostView)
    hostContextById.value[host.id] = {
      hostName: host.name,
      hostname: host.hostname,
      status: host.status
    }
    const id = `workspace:host:${host.id}`
    let workspace = workspaces.value.find(item => item.id === id)
    if (!workspace) {
      const entryKind = HOST_WORKSPACE_ENTRY_PAGES.find(kind => canOpen(kind))
      const entry = entryKind ? makeHostEntry(host.id, host.name, entryKind) : null
      workspace = {
        id,
        type: 'host',
        title: host.name,
        icon: 'Monitor',
        hostId: host.id,
        pages: entry ? [entry] : [],
        activePageId: entry?.id || '', 
        splitPageIds: null,
        splitDirection: 'vertical',
        splitRatio: 0.5,
        closable: true
      }
      workspaces.value.push(workspace)
    } else {
      workspace.title = host.name
      if (workspace.pages.length === 0) {
        const fallbackKind = HOST_WORKSPACE_ENTRY_PAGES.find(kind => canOpen(kind))
        const fallbackPage = fallbackKind ? makeHostEntry(host.id, host.name, fallbackKind) : null
        if (fallbackPage) {
          workspace.pages = [fallbackPage]
          workspace.activePageId = fallbackPage.id
        }
      }
    }
    return workspace
  }

  function openHostWorkspace(host: HostWorkspaceInput): WorkbenchWorkspace | null {
    const preferredSession = host.sessionUuid !== undefined
      ? host.sessionUuid
      : getPreferredSessionUuid(host.id)
    // Selecting a host is still valid even when the current account cannot open
    // a host workspace. Keep focus/Inspector state coherent and let the caller
    // decide whether to navigate to another permitted view.
    selectHostContext(host, preferredSession)
    const hostPageAllowed = HOST_WORKSPACE_ENTRY_PAGES.some(kind => canOpen(kind)) ||
      (Boolean(preferredSession) && canOpen('terminal'))
    if (!hostPageAllowed) return null
    const wasOpen = workspaces.value.some(item => item.type === 'host' && item.hostId === host.id)
    const workspace = ensureHostWorkspace(host)
    touchRecentHost(host.id)
    activateWorkspace(workspace.id)
    // First open starts at the host overview; later switches restore the last active feature tab.
    if (!wasOpen && canOpen('monitor')) {
      const overview = workspace.pages.find(page => page.kind === 'monitor' && page.id === `monitor:${host.id}:overview`)
      if (overview) workspace.activePageId = overview.id
    }
    return workspace
  }

  function buildPage(kind: PageKind, options: PageOpenOptions = {}, workspace?: WorkbenchWorkspace): PageTab {
    if (kind === 'workbench') return homePage()
    const hostBound = HOST_BOUND_PAGES.includes(kind)
    const hostId = options.hostId ?? (hostBound ? workspace?.hostId ?? target.value?.hostId ?? null : null)
    const matchingTarget = target.value?.hostId === hostId
    const hostRecord = hostId === null ? null : hostsById.value[hostId]
    const hostSnapshot = hostId === null ? null : hostContextById.value[hostId]
    const hostName = options.hostName ?? (hostBound
      ? hostRecord?.name ?? hostSnapshot?.hostName ?? (matchingTarget ? target.value?.hostName : null) ?? null
      : null)
    const sessionUuid = kind === 'terminal'
      ? (options.sessionUuid !== undefined
        ? options.sessionUuid
        : hostId === null ? null : getPreferredSessionUuid(hostId))
      : null
    const key = kind === 'terminal'
      ? sessionUuid || 'new'
      : SINGLETON_PAGES.includes(kind) ? 'main' : kind === 'monitor' && workspace?.type === 'host' ? 'overview' : hostId ?? 'global'
    const meta = PAGE_META[kind]
    let title = meta.title
    if (kind === 'terminal' && sessionUuid) {
      title = `${meta.title} · ${hostName || t('会话')} · ${sessionUuid.slice(0, 6)}`
    } else if (hostName && hostBound) {
      title = `${meta.title} · ${hostName}`
    }
    return {
      id: `${kind}:${hostBound ? `${hostId ?? 0}:` : ''}${key}`,
      kind,
      title,
      icon: meta.icon,
      hostId,
      sessionUuid,
      closable: options.closable ?? true
    }
  }

  function canOpen(kind: PageKind): boolean {
    return PAGE_PERMISSION[kind].every(permission => useUserStore().can(permission))
  }

  /**
   * Shared navigation guard for every page-entry surface. Host pages require an
   * explicit host or the host workspace currently on screen; a remembered
   * selection from a global page is deliberately not treated as active context.
   */
  function getPageAvailability(kind: PageKind, options: PageOpenOptions = {}): PageAvailability {
    if (!canOpen(kind)) return 'forbidden'
    if (PAGE_DEFINITIONS[kind].scope !== 'host') return 'available'

    const hostId = options.hostId ?? activeTarget.value?.hostId ?? null
    if (hostId === null) return 'host-required'

    const sessionUuid = kind === 'terminal' && options.sessionUuid !== undefined
      ? options.sessionUuid
      : (options.sessionUuid || (activeTarget.value?.hostId === hostId
        ? activeTarget.value.sessionUuid
        : null) || getPreferredSessionUuid(hostId))

    if (isHostUnavailable(hostId, sessionUuid)) return 'host-unavailable'
    if (kind === 'terminal' && !sessionUuid) return 'session-required'
    return 'available'
  }

  function getHostActionAvailability(
    action: HostOperationAction,
    hostId?: number | null,
    sessionUuid?: string | null
  ): PageAvailability {
    if (action.permission && !useUserStore().can(action.permission)) return 'forbidden'
    if (hostId === undefined) return getPageAvailability(action.pageKind)
    return getPageAvailability(action.pageKind, {
      hostId,
      ...(sessionUuid !== undefined ? { sessionUuid } : {})
    })
  }

  function addOrActivatePage(workspace: WorkbenchWorkspace, page: PageTab): PageTab {
    const existing = workspace.pages.find(item => item.id === page.id)
    if (existing) {
      workspace.activePageId = existing.id
      return existing
    }
    workspace.pages.push(page)
    workspace.activePageId = page.id
    return page
  }

  function openPage(kind: PageKind, options: PageOpenOptions = {}): PageTab | null {
    if (kind !== 'workbench' && getPageAvailability(kind, options) !== 'available') return null
    if (kind === 'workbench') {
      activateWorkspace(HOME_WORKSPACE_ID)
      return pages.value.find(page => page.kind === 'workbench') || homePage()
    }

    let workspace: WorkbenchWorkspace
    if (HOST_BOUND_PAGES.includes(kind)) {
      const hostId = options.hostId ?? activeTarget.value?.hostId
      if (!hostId) return null
      const existing = workspaces.value.find(item => item.type === 'host' && item.hostId === hostId)
      const sameTarget = target.value?.hostId === hostId
      const hostRecord = hostsById.value[hostId]
      const snapshot = hostContextById.value[hostId]
      const hostName = options.hostName ?? (sameTarget ? target.value?.hostName : null) ?? hostRecord?.name ?? snapshot?.hostName ?? existing?.title ?? `Host ${hostId}`
      const hostname = sameTarget ? target.value?.hostname ?? null : hostRecord?.hostname ?? snapshot?.hostname ?? null
      const status = sameTarget ? target.value?.status ?? null : hostRecord?.status ?? snapshot?.status ?? null
      const sessionUuid = options.sessionUuid !== undefined
        ? options.sessionUuid
        : getPreferredSessionUuid(hostId)
      selectHostContext({ id: hostId, name: hostName, hostname, status }, sessionUuid)
      workspace = ensureHostWorkspace({ id: hostId, name: hostName, hostname, status })
      touchRecentHost(hostId)
      activateWorkspace(workspace.id)
    } else {
      workspace = ensureConsoleWorkspace()
      activateWorkspace(workspace.id)
    }

    const page = buildPage(kind, options, workspace)
    return addOrActivatePage(workspace, page)
  }

  function closePage(id: string): void {
    // A retained (v-show) page can emit `closed` while its workspace is in the background.
    // Resolve the owning workspace by page identity instead of assuming the active one.
    const workspace = workspaces.value.find(item => item.pages.some(page => page.id === id))
    if (!workspace) return
    const page = workspace.pages.find(item => item.id === id)
    if (!page || !page.closable) return
    const index = workspace.pages.findIndex(item => item.id === id)
    workspace.pages.splice(index, 1)
    if (workspace.activePageId === id) {
      workspace.activePageId = workspace.pages[Math.max(0, index - 1)]?.id || workspace.pages[0]?.id || ''
    }
    if (workspace.splitPageIds?.includes(id)) workspace.splitPageIds = null
    if ((workspace.type === 'console' || workspace.type === 'host') && workspace.pages.length === 0) closeWorkspace(workspace.id)
  }

  function closeWorkspace(id: string): void {
    const workspace = workspaces.value.find(item => item.id === id)
    if (!workspace || !workspace.closable) return
    const index = workspaces.value.findIndex(item => item.id === id)
    workspaces.value.splice(index, 1)
    const wasActive = activeWorkspaceId.value === id
    if (wasActive) {
      const fallback = workspaces.value[Math.max(0, index - 1)] || workspaces.value[0]
      activeWorkspaceId.value = fallback?.id || HOME_WORKSPACE_ID
      navigationMode.value = fallback?.type === 'console' ? 'management' : 'hosts'
      if (fallback?.type !== 'host') inspectorVisible.value = false
      syncTargetFromWorkspace(fallback || null)
    }
    // Do not leave a dangling target after a background host workspace is closed.
    if (workspace.type === 'host' && target.value?.hostId === workspace.hostId) {
      if (!wasActive && activeWorkspace.value?.type === 'host') syncTargetFromWorkspace(activeWorkspace.value)
      else if (activeWorkspace.value?.type !== 'host' || activeWorkspace.value.hostId !== workspace.hostId) clearTarget()
    }
  }

  function closeHostWorkspace(hostId: number): void {
    closeWorkspace(`workspace:host:${hostId}`)
  }

  function activatePage(id: string): void {
    const workspace = activeWorkspace.value
    if (workspace?.pages.some(item => item.id === id)) workspace.activePageId = id
  }

  function splitPages(otherPageId: string, direction: 'vertical' | 'horizontal' = 'vertical'): void {
    const workspace = activeWorkspace.value
    if (!workspace || workspace.activePageId === otherPageId) return
    if (!workspace.pages.some(page => page.id === otherPageId)) return
    workspace.splitPageIds = [workspace.activePageId, otherPageId]
    workspace.splitDirection = direction
  }

  function clearSplit(): void {
    if (activeWorkspace.value) activeWorkspace.value.splitPageIds = null
  }

  function setSplitRatio(workspaceId: string, ratio: number): void {
    const workspace = workspaces.value.find(item => item.id === workspaceId)
    if (!workspace || !workspace.splitPageIds) return
    workspace.splitRatio = Math.min(0.8, Math.max(0.2, ratio))
  }

  function reorderPage(draggedId: string, targetId: string): void {
    const workspace = activeWorkspace.value
    if (!workspace || draggedId === targetId) return
    const from = workspace.pages.findIndex(page => page.id === draggedId)
    const to = workspace.pages.findIndex(page => page.id === targetId)
    if (from < 0 || to < 0) return
    const [page] = workspace.pages.splice(from, 1)
    workspace.pages.splice(from < to ? to - 1 : to, 0, page)
  }

  function reorderWorkspace(draggedId: string, targetId: string): void {
    if (draggedId === targetId || draggedId === HOME_WORKSPACE_ID) return
    const from = workspaces.value.findIndex(item => item.id === draggedId)
    const to = workspaces.value.findIndex(item => item.id === targetId)
    if (from < 0 || to < 0 || targetId === HOME_WORKSPACE_ID) return
    const [workspace] = workspaces.value.splice(from, 1)
    workspaces.value.splice(from < to ? to - 1 : to, 0, workspace)
  }

  function closeSessionPages(sessionUuid: string): void {
    // Remove the closed session from the shared index immediately so the toolbar,
    // terminal entry points, and session table cannot keep treating it as active.
    for (const [rawHostId, sessions] of Object.entries(sessionsByHostId.value)) {
      const hostId = Number(rawHostId)
      if (!sessions.some(session => session.uuid === sessionUuid)) continue
      sessionsByHostId.value[hostId] = sessions.filter(session => session.uuid !== sessionUuid)
    }
    if (selectedSessionUuid.value === sessionUuid) {
      selectedSessionUuid.value = selectedHostId.value === null
        ? null
        : sessionsByHostId.value[selectedHostId.value]?.[0]?.uuid ?? null
    }
    for (const workspace of workspaces.value) {
      workspace.pages = workspace.pages.filter(page => !(page.kind === 'terminal' && page.sessionUuid === sessionUuid))
      if (!workspace.pages.some(page => page.id === workspace.activePageId)) {
        workspace.activePageId = workspace.pages[0]?.id || ''
      }
      if (workspace.splitPageIds?.includes(`terminal:${workspace.hostId}:${sessionUuid}`)) workspace.splitPageIds = null
    }
  }

  function refreshHostTree(): void {
    hostTreeVersion.value += 1
  }

  function setHostStatusFilter(status: 'ONLINE' | 'OFFLINE' | 'UNKNOWN' | null): void {
    hostStatusFilter.value = status
  }

  function clearHostStatusFilter(): void {
    setHostStatusFilter(null)
  }

  function requestNewSession(): void {
    sessionCreateRequested.value = true
    openPage('sessions')
  }

  function consumeSessionCreateRequest(): void {
    sessionCreateRequested.value = false
  }

  function resetLayout(): void {
    workspaces.value = [homeWorkspace()]
    activeWorkspaceId.value = HOME_WORKSPACE_ID
    selectedHostId.value = null
    selectedSessionUuid.value = null
    quickConnectRequested.value = false
    quickConnectGroupId.value = null
    navigationMode.value = 'hosts'
    treeVisible.value = true
    inspectorVisible.value = false
    processSubView.value = 'process'
    workAreaCollapsed.value = false
    dockCollapsed.value = true
    dockHidden.value = false
    dockTab.value = 'tasks'
    hostStatusFilter.value = null
  }

  watch([workspaces, activeWorkspaceId], () => {
    try {
      const safeWorkspaces = workspaces.value.map(workspace => {
        const pages = workspace.pages.filter(page => page.kind !== 'terminal')
        const activePageId = pages.some(page => page.id === workspace.activePageId)
          ? workspace.activePageId
          : pages[0]?.id || ''
        return { ...workspace, pages, activePageId }
      })
      localStorage.setItem(STORAGE_KEY, JSON.stringify({ workspaces: safeWorkspaces, activeWorkspaceId: activeWorkspaceId.value }))
    } catch {
      // Storage quotas/private mode must not interrupt the console.
    }
  }, { deep: true })

  // Restore target context for a previously active host workspace without restoring any SSH session.
  syncTargetFromWorkspace(activeWorkspace.value)

  return {
    target,
    activeTarget,
    selectedHostDetails,
    activeHostDetails,
    hostsById,
    sessionsByHostId,
    selectedHostId: computed(() => selectedHostId.value),
    selectedSessionUuid: computed(() => selectedSessionUuid.value),
    quickConnectRequested,
    favoriteHostIds,
    recentHostIds,
    workspaces,
    activeWorkspaceId,
    activeWorkspace,
    activeWorkspaceHostId,
    targetWorkspaceActive,
    pages,
    activePage,
    navigationMode,
    setNavigationMode,
    hostTreeVersion,
    treeVisible,
    inspectorVisible,
    processSubView,
    workAreaCollapsed,
    dockCollapsed,
    dockHidden,
    dockTab,
    hostStatusFilter,
    sessionCreateRequested,
    hasTarget,
    selectHostContext,
    updateHostRecord,
    setHostInventory,
    setActiveSessions,
    getHostSessions,
    getPreferredSessionUuid,
    getHostStatus,
    isHostOffline,
    isHostUnavailable,
    removeHost,
    requestQuickConnect,
    consumeQuickConnectRequest,
    toggleHostFavorite,
    touchRecentHost,
    clearTarget,
    activateWorkspace,
    openHostWorkspace,
    closeWorkspace,
    closeHostWorkspace,
    canOpen,
    getPageAvailability,
    getHostActionAvailability,
    openPage,
    closePage,
    activatePage,
    splitPages,
    clearSplit,
    setSplitRatio,
    reorderPage,
    reorderWorkspace,
    closeSessionPages,
    refreshHostTree,
    setHostStatusFilter,
    clearHostStatusFilter,
    requestNewSession,
    consumeSessionCreateRequest,
    resetLayout
  }
})
