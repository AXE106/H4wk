<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useDashboardStore } from '@/stores/dashboard'
import { useWorkbenchStore } from '@/stores/workbench'
import { DASHBOARD_SHORTCUT_PAGES, PAGE_META, type PageKind } from '@/config/pages'
import { useUserStore } from '@/stores/user'
import { useEChart } from '@/composables/useEChart'
import StatCard from '@/components/StatCard.vue'
import type { DashboardStats } from '@/types'
import { t, locale } from '@/i18n'

const workbench = useWorkbenchStore()
const userStore = useUserStore()
const dashboardStore = useDashboardStore()

function openPage(kind: PageKind): void {
  workbench.openPage(kind)
}
const stats = computed<DashboardStats>(() => dashboardStore.stats || {
  totalHosts: 0,
  onlineHosts: 0,
  totalGroups: 0,
  totalUsers: 0,
  auditToday: 0,
  activeSessions: 0,
  activeAlerts: 0,
  offlineHosts: 0,
  unknownHosts: 0
})
const chartEl = ref<HTMLElement | null>(null)
const loadError = ref(false)

/** 主机状态三态，颜色与 StatusTag 语义一致 */
const statusSlices = computed(() => [
  { status: 'ONLINE', value: stats.value.onlineHosts, name: t('在线'), color: 'success' as const },
  { status: 'OFFLINE', value: stats.value.offlineHosts ?? 0, name: t('离线'), color: 'danger' as const },
  { status: 'UNKNOWN', value: stats.value.unknownHosts ?? 0, name: t('未检测'), color: 'warning' as const }
])
const hasHostData = computed(() => stats.value.totalHosts > 0)

const { render, on } = useEChart(chartEl, (palette) => ({
  backgroundColor: 'transparent',
  tooltip: { trigger: 'item', formatter: '{b}: {c} ({d}%)' },
  legend: { bottom: 0, textStyle: { color: palette.muted } },
  series: [
    {
      name: t('主机状态'),
      type: 'pie',
      radius: ['45%', '70%'],
      center: ['50%', '45%'],
      itemStyle: { borderColor: palette.surface, borderWidth: 2 },
      label: { color: palette.text },
      data: statusSlices.value.map(slice => ({
        value: slice.value,
        name: slice.name,
        status: slice.status,
        itemStyle: { color: slice.color === 'success' ? palette.success : slice.color === 'danger' ? palette.danger : palette.warning }
      }))
    }
  ]
}))

// 状态图直接把状态带入主机列表，避免“点击了但没有筛选”的假交互。
on('click', (params: unknown) => {
  const status = (params as { data?: { status?: string } } | null)?.data?.status
  if (status === 'ONLINE' || status === 'OFFLINE' || status === 'UNKNOWN') {
    workbench.setHostStatusFilter(status)
    openPage('hosts')
  }
})

const cards = computed(() => [
  { label: t('纳管主机'), key: 'totalHosts' as const, icon: 'Monitor', tone: 'brand' as const, page: 'hosts' as const },
  { label: t('在线主机'), key: 'onlineHosts' as const, icon: 'CircleCheck', tone: 'success' as const, page: 'hosts' as const },
  { label: t('主机分组'), key: 'totalGroups' as const, icon: 'FolderOpened', tone: 'purple' as const, page: 'groups' as const },
  { label: t('活跃会话'), key: 'activeSessions' as const, icon: 'Link', tone: 'cyan' as const, page: 'sessions' as const },
  { label: t('今日操作'), key: 'auditToday' as const, icon: 'Document', tone: 'warning' as const, page: 'audit' as const },
  { label: t('系统用户'), key: 'totalUsers' as const, icon: 'User', tone: 'danger' as const, page: 'users' as const }
])
const visibleCards = computed(() => cards.value.filter(item => workbench.canOpen(item.page)))

// Dashboard shortcuts are global destinations only. Single-host operations live
// in the host workspace navigation and are never launched with a stale host.
const visibleShortcuts = computed(() => DASHBOARD_SHORTCUT_PAGES
  .filter(kind => workbench.canOpen(kind))
  .map(kind => ({ kind, label: t(PAGE_META[kind].title), icon: PAGE_META[kind].icon })))

const onlineRate = computed(() => stats.value.totalHosts
  ? Math.round((stats.value.onlineHosts / stats.value.totalHosts) * 100)
  : 0)

// 告警文案中的数量用 <strong> 高亮，先按占位符翻译再拆分，保留原有结构
const alertMessage = computed(() => {
  const count = stats.value.activeAlerts
  const marker = String(count)
  const text = t('当前有 {count} 条活动告警，建议尽快处理', { count })
  const index = text.indexOf(marker)
  return index === -1
    ? { before: text, count, after: '' }
    : { before: text.slice(0, index), count, after: text.slice(index + marker.length) }
})

async function loadStats(): Promise<void> {
  loadError.value = false
  try {
    await dashboardStore.load(true)
    await nextTick()
    render()
  } catch {
    // 失败时展示错误态与重试入口，不用全 0 冒充真实统计
    loadError.value = true
  }
}

watch(() => dashboardStore.stats, async () => {
  await nextTick()
  if (dashboardStore.stats) render()
}, { deep: true })

// 图表内的 series/图例文案随语言切换重绘
watch(locale, async () => {
  await nextTick()
  if (!loadError.value && hasHostData.value) render()
})

let refreshTimer: number | undefined

onMounted(() => {
  void loadStats()
  // 与后端 60 秒心跳同步刷新统计，在线数与状态分布随实际连接变化
  refreshTimer = window.setInterval(() => void loadStats(), 60000)
})

onBeforeUnmount(() => {
  if (refreshTimer) window.clearInterval(refreshTimer)
})
</script>

<template>
  <div class="page-container dashboard">
    <el-row :gutter="12">
      <el-col v-if="userStore.can('alert:view') && stats.activeAlerts > 0" :span="24" class="alert-col">
        <button type="button" class="alert-banner" @click="openPage('alerts')">
          <el-icon :size="18"><BellFilled /></el-icon>
          <span class="alert-banner-text">
            {{ alertMessage.before }}<strong>{{ alertMessage.count }}</strong>{{ alertMessage.after }}
          </span>
          <span class="alert-banner-action">{{ $t('前往告警中心') }} <el-icon><ArrowRight /></el-icon></span>
        </button>
      </el-col>
      <el-col v-for="card in visibleCards" :key="card.key" :xs="24" :sm="12" :md="8" :lg="8" :xl="4">
        <StatCard
          :label="card.label"
          :value="stats[card.key]"
          :icon="card.icon"
          :tone="card.tone"
          clickable
          @click="openPage(card.page)"
        />
      </el-col>
    </el-row>

    <el-row :gutter="12">
      <el-col v-if="userStore.can('host:view')" :xs="24" :md="14">
        <div class="panel chart-panel">
          <div class="panel-title">
            {{ $t('主机状态分布') }}
            <el-button v-if="!loadError" link size="small" class="chart-refresh" @click="loadStats">
              <el-icon><Refresh /></el-icon>
            </el-button>
          </div>
          <div v-if="loadError" class="chart-state error">
            <span>{{ $t('统计数据加载失败') }}</span>
            <el-button link type="primary" @click="loadStats">{{ $t('重试') }}</el-button>
          </div>
          <div v-else-if="dashboardStore.loading && !dashboardStore.stats" class="chart-state">
            {{ $t('加载中…') }}
          </div>
          <div v-else-if="!hasHostData" class="chart-state">{{ $t('暂无主机数据') }}</div>
          <div v-show="!loadError && hasHostData" ref="chartEl" class="chart"></div>
        </div>
      </el-col>
      <el-col :xs="24" :md="userStore.can('host:view') ? 10 : 24">
        <div class="panel shortcuts-panel">
          <div class="panel-title">{{ $t('快捷操作') }}</div>
          <div class="shortcut-list">
            <button
              v-for="item in visibleShortcuts"
              :key="item.kind"
              type="button"
              class="shortcut-item"
              @click="openPage(item.kind)"
            >
              <el-icon :size="16"><component :is="item.icon" /></el-icon>
              <strong class="shortcut-text">{{ item.label }}</strong>
            </button>
          </div>
          <div v-if="userStore.can('host:view')" class="health-line">
            <span>{{ $t('主机在线率') }}</span>
            <el-progress :percentage="onlineRate" :stroke-width="8" style="flex: 1" />
          </div>
        </div>
      </el-col>
    </el-row>
  </div>
</template>

<style scoped>
.dashboard {
  gap: var(--space-3);
}
.dashboard :deep(.stat-card) {
  border-color: var(--border-light);
  background: var(--surface-1);
  box-shadow: var(--shadow-panel);
}
.dashboard :deep(.stat-card.clickable:hover) {
  border-color: var(--brand-border);
  background: var(--surface-2);
}
.dashboard :deep(.el-row) {
  margin-top: var(--space-3);
}
.chart-panel,
.shortcuts-panel {
  padding: var(--space-4);
  min-height: 320px;
  height: 100%;
  border-color: var(--border-light);
  background: var(--surface-1);
  box-shadow: var(--shadow-panel);
}
.chart {
  height: 260px;
  width: 100%;
}
.chart-state {
  height: 260px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  font-size: var(--fs-sm);
  color: var(--text-faint);
}
.chart-state.error { color: var(--danger); }
.panel-title {
  display: flex;
  align-items: center;
}
.chart-refresh { margin-left: auto; }
.shortcut-list {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}
.shortcut-item {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  min-width: 0;
  padding: var(--space-2);
  border: 1px solid var(--border-light);
  border-radius: var(--radius-md);
  background: var(--surface-2);
  color: var(--brand);
  font: inherit;
  text-align: left;
  cursor: pointer;
}
.shortcut-item:hover {
  border-color: var(--border-strong);
  background: var(--surface-3);
}
.shortcut-text {
  min-width: 0;
  flex: 1;
  font-size: var(--fs-sm);
  font-weight: 500;
  color: var(--text-primary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.health-line {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  margin-top: var(--space-3);
  padding-top: var(--space-3);
  border-top: 1px solid var(--border-light);
  font-size: var(--fs-sm);
  color: var(--text-muted);
}
.alert-col {
  margin-bottom: var(--space-3);
}
.alert-banner {
  width: 100%;
  display: flex;
  align-items: center;
  gap: var(--space-2);
  padding: var(--space-2) var(--space-3);
  position: relative;
  border: 0;
  border-radius: var(--radius-md);
  background: var(--danger-soft);
  color: var(--danger);
  font: inherit;
  font-size: var(--fs-md);
  text-align: left;
  cursor: pointer;
}
.alert-banner:hover {
  background: color-mix(in srgb, var(--danger-soft) 82%, var(--surface-1));
}
.alert-banner::before {
  content: '';
  position: absolute;
  inset: 9px auto 9px 0;
  width: 3px;
  border-radius: 0 3px 3px 0;
  background: var(--danger);
}
.alert-banner-text {
  flex: 1;
}
.alert-banner-text strong {
  font-size: var(--fs-lg);
  margin: 0 2px;
}
.alert-banner-action {
  display: flex;
  align-items: center;
  gap: var(--space-1);
  font-size: var(--fs-sm);
  flex: none;
}
@media (max-width: 700px) {
  .shortcut-list { grid-template-columns: 1fr; }
  .chart-panel, .shortcuts-panel { height: auto; }
}
</style>
