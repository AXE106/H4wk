<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { listCredentials } from '@/api/credential'
import { monitorApi } from '@/api/operations'
import { useEChart } from '@/composables/useEChart'
import { useWorkbenchStore } from '@/stores/workbench'
import { useDashboardStore } from '@/stores/dashboard'
import { t, locale } from '@/i18n'
import type { CredentialView, HostInfo, MetricSnapshot, MetricHistory } from '@/types'


const props = withDefaults(defineProps<{
  embedded?: boolean
  targetHostId?: number | null
}>(), {
  embedded: false,
  targetHostId: null
})

const workbench = useWorkbenchStore()
const dashboardStore = useDashboardStore()
const hosts = computed(() => Object.values(workbench.hostsById))
const credentials = ref<CredentialView[]>([])
const hostId = computed(() => props.targetHostId ?? workbench.selectedHostId)
const credentialId = ref<number | null>(null)
const info = ref<HostInfo | null>(null)
const snapshot = ref<MetricSnapshot | null>(null)
const history = ref<MetricHistory>({ points: [] })
const loading = ref(false)
const historyLoading = ref(false)
const showCredentialPicker = ref(false)

const hostOffline = computed(() => !hostId.value || workbench.isHostUnavailable(hostId.value))



const chartEl = ref<HTMLElement | null>(null)

function fmtBytes(v: number | null | undefined): string {
  if (v == null || v <= 0) return '-'
  const units = ['B', 'KB', 'MB', 'GB', 'TB']
  let i = 0
  let x = v
  while (x >= 1024 && i < units.length - 1) { x /= 1024; i++ }
  return `${x.toFixed(1)} ${units[i]}`
}

async function onHostChange(): Promise<void> {
  credentialId.value = null
  showCredentialPicker.value = false
  credentials.value = []
  info.value = null
  snapshot.value = null
  history.value = { points: [] }
  if (!hostId.value) return
  try {
    credentials.value = await listCredentials(hostId.value)
  } catch { credentials.value = [] }
  await loadHistory()
}

async function loadHistory(): Promise<void> {
  if (!hostId.value) return
  historyLoading.value = true
  try {
    history.value = await monitorApi.history(hostId.value, 60)
    await nextTick()
    render()
  } catch {
    history.value = { points: [] }
  } finally {
    historyLoading.value = false
  }
}

async function collect(silent = false): Promise<void> {
  if (!hostId.value) {
    ElMessage.warning(t('请先选择主机'))
    return
  }
  // 离线 / 死亡主机禁止执行采集操作
  if (hostOffline.value) {
    if (!silent) ElMessage.warning(t('主机已离线，无法执行采集操作'))
    return
  }
  loading.value = true
  try {
    // 串行：先写入本次采集，再读取历史，避免并发导致图表缺少最新点
    const i = await monitorApi.info(hostId.value, credentialId.value)
    const s = await monitorApi.collect(hostId.value, credentialId.value)
    const h = await monitorApi.history(hostId.value, 60)
    info.value = i
    snapshot.value = s
    history.value = h
    if (!silent) ElMessage.success(t('指标采集成功'))
    await nextTick()
    render()
  } catch {
    // 采集失败会由后端回写离线状态，立即刷新主机树与统计
    workbench.refreshHostTree()
    dashboardStore.invalidate()
    void dashboardStore.load(true).catch(() => undefined)
  }
  finally { loading.value = false }
}

const { render } = useEChart(chartEl, (palette) => {
  const pts = history.value.points
  return {
    backgroundColor: 'transparent',
    // 无历史数据时给出明确提示，避免渲染空坐标轴被误认为"数据为 0"
    graphic: pts.length === 0 ? [{
      type: 'text',
      left: 'center',
      top: 'middle',
      style: { text: t('暂无历史数据'), fill: palette.muted, fontSize: 12 }
    }] : [],
    tooltip: { trigger: 'axis' },
    legend: { data: ['CPU', t('内存'), t('磁盘')], textStyle: { color: palette.muted }, top: 0 },
    grid: { left: 45, right: 20, top: 36, bottom: 28 },
    xAxis: {
      type: 'category',
      data: pts.map(p => p.time.slice(11, 19)),
      axisLine: { lineStyle: { color: palette.border } },
      axisLabel: { color: palette.muted }
    },
    yAxis: {
      type: 'value', min: 0, max: 100,
      axisLabel: { color: palette.muted, formatter: '{value}%' },
      splitLine: { lineStyle: { color: palette.split } }
    },
    series: [
      { name: 'CPU', type: 'line', smooth: true, showSymbol: false,
        data: pts.map(p => p.cpuUsage), lineStyle: { color: palette.brand }, itemStyle: { color: palette.brand } },
      { name: t('内存'), type: 'line', smooth: true, showSymbol: false,
        data: pts.map(p => p.memUsage), lineStyle: { color: palette.purple }, itemStyle: { color: palette.purple } },
      { name: t('磁盘'), type: 'line', smooth: true, showSymbol: false,
        data: pts.map(p => p.diskUsage), lineStyle: { color: palette.warning }, itemStyle: { color: palette.warning } }
    ]
  }
})

// 图表文案由 t() 生成，切换语言后需要重建 option 才能刷新系列名与图例
watch(() => locale.value, () => {
  if (hostId.value) render()
})

function selectHost(id: number): void {
  const host = workbench.hostsById[id]
  workbench.selectHostContext(host || { id }, workbench.getPreferredSessionUuid(id))
}

watch(hostId, (id, previous) => {
  if (id && id !== previous) void onHostChange()
})

onMounted(() => { if (hostId.value) void onHostChange() })
</script>

<template>
  <div class="page" :class="{ embedded }">
    <div class="page-header">
      <div v-if="!embedded">
        <h2 class="page-title">{{ $t('资源监控') }}</h2>
      </div>
      <div class="header-actions" :class="{ 'compact-actions': embedded }">
        <el-select v-if="!embedded" :model-value="hostId" :placeholder="$t('请选择主机')" style="width: 180px" @change="selectHost">
          <el-option v-for="h in hosts" :key="h.id" :label="h.name" :value="h.id" />
        </el-select>
        <el-button link size="small" :disabled="!hostId" @click="showCredentialPicker = !showCredentialPicker">
          {{ showCredentialPicker ? $t('隐藏凭据') : $t('指定凭据') }}
        </el-button>
        <el-select v-if="showCredentialPicker" v-model="credentialId" :placeholder="$t('默认凭据')" clearable style="width: 160px">
          <el-option v-for="c in credentials" :key="c.id" :label="c.name" :value="c.id" />
        </el-select>
        <el-button type="primary" :loading="loading" :disabled="!hostId || hostOffline" @click="collect">
          <el-icon><Refresh /></el-icon>{{ $t('采集指标') }}
        </el-button>
        <span v-if="hostOffline" class="offline-hint">{{ $t('主机离线，禁止执行操作') }}</span>
      </div>
    </div>

    <el-row :gutter="16" v-if="snapshot">
      <el-col :span="6"><div class="panel metric-card">
        <div class="metric-label">{{ $t('CPU 使用率') }}</div>
        <div class="metric-value">{{ snapshot.cpuUsage }}%</div>
        <el-progress :percentage="snapshot.cpuUsage" color="var(--brand)" :show-text="false" />
      </div></el-col>
      <el-col :span="6"><div class="panel metric-card">
        <div class="metric-label">{{ $t('内存使用率') }}</div>
        <div class="metric-value">{{ snapshot.memUsage }}%</div>
        <el-progress :percentage="snapshot.memUsage" color="var(--purple)" :show-text="false" />
        <div class="metric-sub">{{ fmtBytes(snapshot.memUsed) }} / {{ fmtBytes(snapshot.memTotal) }}</div>
      </div></el-col>
      <el-col :span="6"><div class="panel metric-card">
        <div class="metric-label">{{ $t('磁盘使用率') }}</div>
        <div class="metric-value">{{ snapshot.diskUsage }}%</div>
        <el-progress :percentage="snapshot.diskUsage" color="var(--warning)" :show-text="false" />
        <div class="metric-sub">{{ fmtBytes(snapshot.diskUsed) }} / {{ fmtBytes(snapshot.diskTotal) }}</div>
      </div></el-col>
      <el-col :span="6"><div class="panel metric-card">
        <div class="metric-label">{{ $t('负载 / 网络') }}</div>
        <div class="metric-value small">{{ snapshot.loadAverage || '-' }}</div>
        <div class="metric-sub">↓ {{ fmtBytes(snapshot.netRxBytes) }} · ↑ {{ fmtBytes(snapshot.netTxBytes) }}</div>
      </div></el-col>
    </el-row>

    <el-row :gutter="16" class="section-row" v-if="snapshot || history.points.length">
      <el-col :span="info ? 16 : 24">
        <div class="panel chart-panel">
          <div class="panel-title">{{ $t('资源使用趋势') }}</div>
          <div ref="chartEl" class="chart"></div>
        </div>
      </el-col>
      <el-col v-if="info" :span="8">
        <div class="panel info-panel">
          <div class="panel-title">{{ $t('主机信息') }}</div>
          <template v-if="info">
            <div class="info-row"><span>{{ $t('主机名') }}</span><strong>{{ info.hostname }}</strong></div>
            <div class="info-row"><span>{{ $t('操作系统') }}</span><strong>{{ info.osName }}</strong></div>
            <div class="info-row"><span>{{ $t('内核') }}</span><strong>{{ info.kernel }}</strong></div>
            <div class="info-row"><span>{{ $t('架构') }}</span><strong>{{ info.architecture }}</strong></div>
            <div class="info-row"><span>{{ $t('CPU 型号') }}</span><strong>{{ info.cpuModel }}</strong></div>
            <div class="info-row"><span>{{ $t('CPU 核心') }}</span><strong>{{ info.cpuCores }}</strong></div>
            <div class="info-row"><span>{{ $t('内存总量') }}</span><strong>{{ fmtBytes(info.totalMemoryBytes) }}</strong></div>
            <div class="info-row"><span>{{ $t('运行时长') }}</span><strong>{{ info.uptime }}</strong></div>
          </template>
          <div v-else class="empty">{{ $t('尚未采集') }}</div>
        </div>
      </el-col>
    </el-row>

    <div class="panel empty-panel" v-if="!snapshot && !history.points.length">
      <el-icon :size="32" color="var(--border)"><TrendCharts /></el-icon>
      <p>{{ historyLoading ? $t('正在读取历史数据') : $t('暂无历史数据') }}</p>
      <el-button type="primary" plain :loading="loading" :disabled="!hostId || hostOffline" @click="collect">{{ $t('采集指标') }}</el-button>
    </div>
  </div>
</template>

<style scoped>
.embedded .page-header { min-height: 0; flex-wrap: wrap; gap: var(--space-2); }
.embedded :deep(.el-col-6) { max-width: 50%; flex: 0 0 50%; }
.embedded :deep(.el-col-16),
.embedded :deep(.el-col-8) { max-width: 100%; flex: 0 0 100%; }
.compact-actions { width: 100%; justify-content: flex-end; }
.offline-hint { color: var(--danger); font-size: var(--fs-xs); white-space: nowrap; }
.embedded .metric-card { padding: var(--space-2) var(--space-3); }
.embedded .chart-panel, .embedded .info-panel { height: 260px; }
.embedded .chart { height: 200px; }
.metric-card { padding: var(--space-3); }
.metric-label { color: var(--text-muted); font-size: var(--fs-sm); }
.metric-value { font-size: 24px; font-weight: 600; margin: var(--space-2) 0; }
.metric-value.small { font-size: var(--fs-lg); }
.metric-sub { color: var(--text-muted); font-size: var(--fs-xs); margin-top: var(--space-2); }
.section-row { margin-top: 0; }
.chart-panel, .info-panel { padding: var(--space-3); height: 300px; }
.chart { height: 240px; width: 100%; }
.info-row { display: flex; justify-content: space-between; gap: var(--space-3); padding: var(--space-2) 0; border-bottom: 1px solid var(--border-light); font-size: var(--fs-sm); }
.info-row span { color: var(--text-muted); }
.info-row strong { font-weight: 500; text-align: right; }
.empty-panel { min-height: 180px; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: var(--space-2); color: var(--text-muted); }
</style>
