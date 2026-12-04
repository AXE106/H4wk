<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useTaskActivityStore } from '@/stores/taskActivity'
import { useAlertStore } from '@/stores/alert'
import { useWorkbenchStore } from '@/stores/workbench'
import { useUserStore } from '@/stores/user'
import { locale } from '@/i18n'

const workbench = useWorkbenchStore()
const userStore = useUserStore()
const alertStore = useAlertStore()
const taskActivity = useTaskActivityStore()
const tasks = computed(() => taskActivity.recentTasks)
const loading = computed(() => taskActivity.loading)
const activeTab = ref<'tasks' | 'events'>('tasks')
const canViewTasks = computed(() => userStore.can('task:view'))
const canViewEvents = computed(() => userStore.can('alert:view'))
// Global management mode stays cross-host. In host mode, scope activity only
// to the host whose workspace is actually active (not merely remembered selection).
const targetHostId = computed<number | null>(() => {
  if (workbench.navigationMode === 'management') return null
  // In host mode, no active host means no host-scoped activity; never fall back
  // to showing all hosts merely because a host is selected but not opened.
  return workbench.activeTarget?.hostId ?? -1
})

const visibleTasks = computed(() => tasks.value
  .filter(task => targetHostId.value === null || task.hostId === targetHostId.value)
  .slice(0, 10))
const visibleEvents = computed(() => (alertStore.summary?.recent || [])
  .filter(event => targetHostId.value === null || event.hostId === targetHostId.value)
  .slice(0, 10))

let stopAlertPolling: (() => void) | null = null

function timeText(value: string | null): string {
  if (!value) return '—'
  const date = new Date(value)
  return date.toLocaleTimeString(locale.value === 'en' ? 'en-GB' : 'zh-CN', { hour12: false })
}

async function refresh(): Promise<void> {
  const requests: Promise<unknown>[] = []
  if (canViewTasks.value) requests.push(taskActivity.refresh())
  if (canViewEvents.value) requests.push(alertStore.load(true).catch(() => undefined))
  await Promise.all(requests)
}

onMounted(() => {
  if (!canViewTasks.value && canViewEvents.value) activeTab.value = 'events'
  if (canViewEvents.value) stopAlertPolling = alertStore.startPolling()
  void refresh()
})
onBeforeUnmount(() => {
  stopAlertPolling?.()
  stopAlertPolling = null
})
</script>

<template>
  <section class="inspector-activity">
    <header class="activity-header">
      <nav class="activity-tabs" :aria-label="$t('任务与事件')">
        <button v-if="canViewTasks" type="button" :class="{ active: activeTab === 'tasks' }" @click="activeTab = 'tasks'">{{ $t('任务') }}</button>
        <button v-if="canViewEvents" type="button" :class="{ active: activeTab === 'events' }" @click="activeTab = 'events'">{{ $t('事件') }}</button>
      </nav>
      <button type="button" class="activity-refresh" :aria-label="$t('刷新')" @click="refresh">
        <el-icon :class="{ spinning: loading }"><Refresh /></el-icon>
      </button>
    </header>

    <div v-if="activeTab === 'tasks' && canViewTasks" class="activity-list">
      <div v-for="task in visibleTasks" :key="task.id" class="activity-row">
        <span class="activity-state" :class="`state-${task.status.toLowerCase()}`" />
        <div class="activity-main">
          <strong>{{ task.moduleName || $t('任务') }}</strong>
          <small>{{ task.hostName || $t('全局') }} · {{ timeText(task.createdAt) }}</small>
        </div>
        <span class="activity-status">{{ $t(task.status) }}</span>
      </div>
      <div v-if="!visibleTasks.length" class="activity-empty">{{ $t('暂无任务记录') }}</div>
    </div>

    <div v-else-if="activeTab === 'events' && canViewEvents" class="activity-list">
      <div v-for="event in visibleEvents" :key="event.id" class="activity-row">
        <span class="activity-state" :class="`state-${event.level.toLowerCase()}`" />
        <div class="activity-main">
          <strong>{{ $localizeAlertMessage(event.message) }}</strong>
          <small>{{ event.hostName || $t('全局') }} · {{ timeText(event.triggeredAt) }}</small>
        </div>
        <span class="activity-status">{{ $t(event.level) }}</span>
      </div>
      <div v-if="!visibleEvents.length" class="activity-empty">{{ $t('暂无活动事件') }}</div>
    </div>
  </section>
</template>

<style scoped>
.inspector-activity { display: flex; flex-direction: column; min-height: 0; height: 100%; }
.activity-header { display: flex; align-items: center; justify-content: space-between; padding: 2px 0 var(--space-2); border-bottom: var(--divider); }
.activity-tabs { display: inline-flex; align-items: center; gap: 3px; }
.activity-tabs button { padding: 6px 10px; border: 1px solid transparent; border-radius: var(--radius-sm); background: transparent; color: var(--text-muted); cursor: pointer; font: inherit; font-size: var(--font-size-xs); }
.activity-tabs button.active { border-color: var(--border-light); background: var(--surface-2); color: var(--text-primary); font-weight: 620; }
.activity-refresh { display: grid; place-items: center; width: 28px; height: 28px; border: 1px solid transparent; border-radius: var(--radius-sm); background: transparent; color: var(--text-muted); cursor: pointer; }
.activity-refresh:hover { border-color: var(--border-light); background: var(--surface-hover); color: var(--text-primary); }
.activity-list { overflow-y: auto; padding: var(--space-1) 0; }
.activity-row { display: flex; align-items: center; gap: var(--space-2); min-height: 52px; padding: 8px 2px; border-bottom: var(--divider); }
.activity-state { width: 7px; height: 7px; flex: none; border-radius: var(--radius-pill); background: var(--text-faint); }
.activity-state.state-running, .activity-state.state-success, .activity-state.state-resolved, .activity-state.state-info { background: var(--success); }
.activity-state.state-warning, .activity-state.state-pending { background: var(--warning); }
.activity-state.state-failed, .activity-state.state-error, .activity-state.state-critical { background: var(--danger); }
.activity-main { display: flex; flex: 1; flex-direction: column; min-width: 0; gap: 3px; }
.activity-main strong { overflow: hidden; color: var(--text-primary); font-size: var(--font-size-xs); font-weight: 550; text-overflow: ellipsis; white-space: nowrap; }
.activity-main small { overflow: hidden; color: var(--text-faint); font-size: var(--font-size-2xs); text-overflow: ellipsis; white-space: nowrap; }
.activity-status { flex: none; color: var(--text-muted); font-size: var(--font-size-2xs); }
.activity-empty { padding: var(--space-6) var(--space-1); color: var(--text-faint); font-size: var(--font-size-xs); text-align: center; }
.spinning { animation: spin .9s linear infinite; }
@keyframes spin { to { transform: rotate(360deg); } }
</style>
