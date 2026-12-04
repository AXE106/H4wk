<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { alertApi } from '@/api/alert'
import { pageHosts } from '@/api/host'
import { useAlertStore } from '@/stores/alert'
import StatCard from '@/components/StatCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import EmptyState from '@/components/EmptyState.vue'
import { useUserStore } from '@/stores/user'
import type {
  AlertEventView, AlertLevel, AlertRuleRequest, AlertRuleView, HostView
} from '@/types'
import { t } from '@/i18n'

const alertStore = useAlertStore()
const userStore = useUserStore()
const summary = computed(() => alertStore.summary)
const rules = ref<AlertRuleView[]>([])
const hosts = ref<HostView[]>([])
const events = ref<AlertEventView[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)
const statusFilter = ref('')
const levelFilter = ref('')
const keyword = ref('')
const tab = ref<'events' | 'rules'>('events')
const loading = ref(false)
const rulesLoading = ref(false)
const rulesLoaded = ref(false)
const autoRefresh = ref(true)
const dialogVisible = ref(false)
const submitting = ref(false)
const editingId = ref<number | null>(null)

withDefaults(defineProps<{ embedded?: boolean }>(), { embedded: false })

const form = reactive<AlertRuleRequest>({
  name: '',
  hostId: null,
  metric: 'CPU',
  comparator: 'GT',
  threshold: 80,
  level: 'WARNING',
  enabled: true,
  silenceMinutes: 30,
  description: ''
})

const metricOptions = computed(() => [
  { value: 'CPU', label: t('CPU 使用率') },
  { value: 'MEMORY', label: t('内存使用率') },
  { value: 'DISK', label: t('磁盘使用率') },
  { value: 'LOAD', label: t('系统负载') }
])

const comparatorOptions = computed(() => [
  { value: 'GT', label: t('大于') },
  { value: 'GE', label: t('大于等于') },
  { value: 'LT', label: t('小于') },
  { value: 'LE', label: t('小于等于') }
])

const levelOptions = computed(() => [
  { value: 'INFO', label: t('提示') },
  { value: 'WARNING', label: t('警告') },
  { value: 'CRITICAL', label: t('严重') }
])

const statusOptions = computed(() => [
  { value: 'FIRING', label: t('触发中') },
  { value: 'ACKNOWLEDGED', label: t('已确认') },
  { value: 'RESOLVED', label: t('已恢复') }
])

const dialogTitle = computed(() => (editingId.value ? t('编辑告警规则') : t('新建告警规则')))
let timer: number | undefined
let stopSummaryPolling: (() => void) | null = null
let inFlight = false
let disposed = false

function metricLabel(metric: string): string {
  return metricOptions.value.find(item => item.value === metric)?.label || metric
}

function comparatorLabel(comparator: string): string {
  return comparatorOptions.value.find(item => item.value === comparator)?.label || comparator
}

function levelLabel(level: string): string {
  return levelOptions.value.find(item => item.value === level)?.label || level
}

function statusLabel(status: string): string {
  return statusOptions.value.find(item => item.value === status)?.label || status
}

function levelTagType(level: AlertLevel): 'danger' | 'warning' | 'info' {
  if (level === 'CRITICAL') return 'danger'
  if (level === 'WARNING') return 'warning'
  return 'info'
}

function formatTime(value: string | null): string {
  return value ? new Date(value).toLocaleString() : '-'
}

function conditionText(rule: { metric: string; comparator: string; threshold: number }): string {
  const unit = rule.metric === 'LOAD' ? '' : '%'
  return `${metricLabel(rule.metric)} ${comparatorLabel(rule.comparator)} ${rule.threshold}${unit}`
}

function resetForm(): void {
  editingId.value = null
  form.name = ''
  form.hostId = null
  form.metric = 'CPU'
  form.comparator = 'GT'
  form.threshold = 80
  form.level = 'WARNING'
  form.enabled = true
  form.silenceMinutes = 30
  form.description = ''
}

async function loadOverview(): Promise<void> {
  await alertStore.load(true)
  if (disposed) return
  if (userStore.can('alert:manage') && userStore.can('host:view')) {
    const hostPage = await pageHosts({ page: 0, size: 200 })
    hosts.value = hostPage.content
  }
}

async function loadEvents(): Promise<void> {
  if (inFlight) return
  inFlight = true
  loading.value = true
  try {
    const data = await alertApi.listEvents({
      status: statusFilter.value || undefined,
      level: levelFilter.value || undefined,
      keyword: keyword.value || undefined,
      page: page.value - 1,
      size: pageSize.value
    })
    if (disposed) return
    events.value = data.content
    total.value = data.total
  } catch {
    // 错误由请求拦截器统一处理
  } finally {
    inFlight = false
    loading.value = false
  }
}

async function refreshRules(): Promise<void> {
  rulesLoading.value = true
  try {
    rules.value = await alertApi.listRules()
    rulesLoaded.value = true
    await alertStore.load(true)
  } catch {
    // 错误由请求拦截器统一处理
  } finally {
    rulesLoading.value = false
  }
}

function onFilterChange(): void {
  page.value = 1
  void loadEvents()
}

function refreshCurrentTab(): void {
  if (tab.value === 'events') {
    void loadOverview()
    void loadEvents()
  } else {
    void refreshRules()
  }
}

function openCreate(): void {
  resetForm()
  dialogVisible.value = true
}

function openEdit(rule: AlertRuleView): void {
  editingId.value = rule.id
  form.name = rule.name
  form.hostId = rule.hostId
  form.metric = rule.metric
  form.comparator = rule.comparator
  form.threshold = rule.threshold
  form.level = rule.level
  form.enabled = rule.enabled
  form.silenceMinutes = rule.silenceMinutes
  form.description = rule.description || ''
  dialogVisible.value = true
}

async function submitRule(): Promise<void> {
  if (!form.name.trim()) {
    ElMessage.warning(t('请输入规则名称'))
    return
  }
  submitting.value = true
  try {
    const payload: AlertRuleRequest = { ...form, name: form.name.trim(), description: form.description || undefined }
    if (editingId.value) {
      await alertApi.updateRule(editingId.value, payload)
      ElMessage.success(t('告警规则已更新'))
    } else {
      await alertApi.createRule(payload)
      ElMessage.success(t('告警规则已创建'))
    }
    dialogVisible.value = false
    await refreshRules()
  } catch {
    // 错误由请求拦截器统一处理
  } finally {
    submitting.value = false
  }
}

async function toggleRule(rule: AlertRuleView, value: boolean): Promise<void> {
  let updated = false
  try {
    await alertApi.updateRule(rule.id, {
      name: rule.name,
      hostId: rule.hostId,
      metric: rule.metric,
      comparator: rule.comparator,
      threshold: rule.threshold,
      level: rule.level,
      enabled: value,
      silenceMinutes: rule.silenceMinutes,
      description: rule.description || undefined
    })
    updated = true
    ElMessage.success(value ? t('规则已启用') : t('规则已停用'))
  } catch {
    // 错误由请求拦截器统一处理
  } finally {
    if (updated) await refreshRules()
  }
}

async function removeRule(rule: AlertRuleView): Promise<void> {
  try {
    await ElMessageBox.confirm(
      t('确定删除规则「{name}」吗？相关活动告警会自动恢复。', { name: rule.name }),
      t('删除告警规则'),
      { type: 'warning' }
    )
    await alertApi.removeRule(rule.id)
    ElMessage.success(t('规则已删除'))
    await refreshRules()
  } catch {
    // 用户取消或由拦截器处理
  }
}

async function acknowledge(event: AlertEventView): Promise<void> {
  try {
    await alertApi.acknowledge(event.id)
    ElMessage.success(t('告警已确认'))
    await Promise.all([loadEvents(), alertStore.load(true)])
  } catch {
    // 错误由请求拦截器统一处理
  }
}

async function resolveEvent(event: AlertEventView): Promise<void> {
  try {
    await ElMessageBox.confirm(t('确定将该告警标记为已恢复吗？'), t('恢复告警'), { type: 'warning' })
    await alertApi.resolve(event.id)
    ElMessage.success(t('告警已恢复'))
    await Promise.all([loadEvents(), alertStore.load(true)])
  } catch {
    // 用户取消或由拦截器处理
  }
}

watch(tab, (value) => {
  if (value === 'events') void loadEvents()
  else if (!rulesLoaded.value) void refreshRules()
})

onMounted(async () => {
  if (userStore.can('alert:view')) stopSummaryPolling = alertStore.startPolling()
  try {
    await loadOverview()
    await loadEvents()
  } catch {
    // 错误由请求拦截器统一处理
  }
  timer = window.setInterval(() => {
    if (autoRefresh.value && !dialogVisible.value) {
      if (tab.value === 'events') void loadEvents()
    }
  }, 15000)
})

onBeforeUnmount(() => {
  disposed = true
  if (timer) window.clearInterval(timer)
  stopSummaryPolling?.()
  stopSummaryPolling = null
})
</script>

<template>
  <div class="page alert-center" :class="{ embedded }">
    <div class="page-header">
      <div v-if="!embedded">
        <h2 class="page-title">{{ $t('告警中心') }}</h2>
        <p class="page-subtitle">{{ $t('基于真实采集指标评估阈值，集中确认与恢复告警事件') }}</p>
      </div>
      <div class="toolbar">
        <el-switch v-model="autoRefresh" :active-text="$t('自动刷新')" />
        <el-button :loading="loading || rulesLoading" @click="refreshCurrentTab">
          <el-icon><Refresh /></el-icon>{{ $t('刷新') }}
        </el-button>
        <el-button v-if="userStore.can('alert:manage') && userStore.can('host:view')" type="primary" @click="openCreate">
          <el-icon><Plus /></el-icon>{{ $t('新建规则') }}
        </el-button>
      </div>
    </div>

    <el-row :gutter="16">
      <el-col :xs="24" :sm="12" :md="6">
        <StatCard :label="$t('活动告警')" :value="summary?.activeTotal || 0" icon="Bell" tone="danger"
                  :hint="$t('触发中 {firing} · 已确认 {acknowledged}', { firing: summary?.firing || 0, acknowledged: summary?.acknowledged || 0 })" />
      </el-col>
      <el-col :xs="24" :sm="12" :md="6">
        <StatCard :label="$t('严重告警')" :value="summary?.critical || 0" icon="WarningFilled" tone="warning" />
      </el-col>
      <el-col :xs="24" :sm="12" :md="6">
        <StatCard :label="$t('警告告警')" :value="summary?.warning || 0" icon="Warning" tone="warning" />
      </el-col>
      <el-col :xs="24" :sm="12" :md="6">
        <StatCard :label="$t('启用规则')" :value="summary?.enabledRules || 0" icon="SetUp" tone="brand"
                  :hint="$t('共 {n} 条规则', { n: summary?.totalRules || 0 })" />
      </el-col>
    </el-row>

    <div class="panel alert-panel">
      <el-tabs v-model="tab" class="alert-tabs">
        <el-tab-pane :label="$t('告警事件')" name="events">
          <div class="toolbar filter-bar">
            <el-select v-model="statusFilter" size="small" :placeholder="$t('全部状态')" clearable style="width: 124px" @change="onFilterChange">
              <el-option v-for="item in statusOptions" :key="item.value" :label="item.label" :value="item.value" />
            </el-select>
            <el-select v-model="levelFilter" size="small" :placeholder="$t('全部级别')" clearable style="width: 112px" @change="onFilterChange">
              <el-option v-for="item in levelOptions" :key="item.value" :label="item.label" :value="item.value" />
            </el-select>
            <el-input v-model="keyword" size="small" :placeholder="$t('搜索主机 / 规则 / 消息')" clearable style="width: 220px"
                      @keyup.enter="onFilterChange" @clear="onFilterChange" />
          </div>

          <el-table :data="events" v-loading="loading" class="alert-table">
            <el-table-column :label="$t('级别')" width="96">
              <template #default="{ row }">
                <el-tag :type="levelTagType(row.level)" size="small">{{ levelLabel(row.level) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column :label="$t('告警内容')" min-width="260">
              <template #default="{ row }">{{ $localizeAlertMessage(row.message) }}</template>
            </el-table-column>
            <el-table-column prop="hostName" :label="$t('主机')" width="150" />
            <el-table-column :label="$t('状态')" width="110">
              <template #default="{ row }"><StatusTag :status="row.status" :label="statusLabel(row.status)" /></template>
            </el-table-column>
            <el-table-column :label="$t('最近发生')" width="165">
              <template #default="{ row }">{{ formatTime(row.lastSeenAt) }}</template>
            </el-table-column>
            <el-table-column :label="$t('处理')" width="150" fixed="right">
              <template #default="{ row }">
                <el-button v-if="userStore.can('alert:manage') && row.status === 'FIRING'" link type="warning" @click="acknowledge(row)">{{ $t('确认') }}</el-button>
                <el-button v-if="userStore.can('alert:manage') && row.status !== 'RESOLVED'" link type="success" @click="resolveEvent(row)">{{ $t('恢复') }}</el-button>
                <span v-if="row.status === 'RESOLVED'" class="muted">
                  {{ row.resolvedBy === 'auto' ? $t('自动恢复') : $t('由 {name} 恢复', { name: row.resolvedBy || '-' }) }}
                </span>
              </template>
            </el-table-column>
            <template #empty>
              <EmptyState icon="Bell" :title="$t('暂无告警事件')" :description="$t('采集指标命中阈值后会自动生成告警')" />
            </template>
          </el-table>

          <el-pagination
            v-model:current-page="page"
            v-model:page-size="pageSize"
            :total="total"
            :page-sizes="[20, 50, 100]"
            layout="total, sizes, prev, pager, next"
            class="pagination"
            @current-change="loadEvents"
            @size-change="onFilterChange"
          />
        </el-tab-pane>

        <el-tab-pane :label="$t('告警规则')" name="rules">
          <el-table :data="rules" v-loading="rulesLoading" class="alert-table">
            <el-table-column prop="name" :label="$t('规则名称')" min-width="160" />
            <el-table-column :label="$t('作用范围')" width="150">
              <template #default="{ row }">{{ row.hostName || $t('全部主机') }}</template>
            </el-table-column>
            <el-table-column :label="$t('触发条件')" min-width="200">
              <template #default="{ row }">{{ conditionText(row) }}</template>
            </el-table-column>
            <el-table-column :label="$t('级别')" width="96">
              <template #default="{ row }">
                <el-tag :type="levelTagType(row.level)" size="small">{{ levelLabel(row.level) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column :label="$t('静默')" width="90">
              <template #default="{ row }">{{ $t('{n} 分钟', { n: row.silenceMinutes }) }}</template>
            </el-table-column>
            <el-table-column :label="$t('启用')" width="90">
              <template #default="{ row }">
                <el-switch v-if="userStore.can('alert:manage')" :model-value="row.enabled" @change="(value: string | number | boolean) => toggleRule(row, Boolean(value))" />
              </template>
            </el-table-column>
            <el-table-column :label="$t('更新时间')" width="165">
              <template #default="{ row }">{{ formatTime(row.updatedAt) }}</template>
            </el-table-column>
            <el-table-column v-if="userStore.can('alert:manage')" :label="$t('操作')" width="130" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openEdit(row)">{{ $t('编辑') }}</el-button>
                <el-button link type="danger" @click="removeRule(row)">{{ $t('删除') }}</el-button>
              </template>
            </el-table-column>
            <template #empty>
              <EmptyState icon="SetUp" :title="$t('暂无告警规则')" :description="$t('点击「新建规则」添加第一条阈值规则')" />
            </template>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </div>

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="560px">
      <el-form label-position="top">
        <el-form-item :label="$t('规则名称')">
          <el-input v-model="form.name" maxlength="128" show-word-limit :placeholder="$t('例如：核心业务 CPU 过高')" />
        </el-form-item>
        <el-form-item :label="$t('作用范围')">
          <el-select v-model="form.hostId" :placeholder="$t('全部主机（留空）')" clearable filterable style="width: 100%">
            <el-option v-for="h in hosts" :key="h.id" :label="`${h.name}（${h.hostname}）`" :value="h.id" />
          </el-select>
        </el-form-item>
        <div class="form-grid">
          <el-form-item :label="$t('监控指标')">
            <el-select v-model="form.metric" style="width: 100%">
              <el-option v-for="item in metricOptions" :key="item.value" :label="item.label" :value="item.value" />
            </el-select>
          </el-form-item>
          <el-form-item :label="$t('比较方式')">
            <el-select v-model="form.comparator" style="width: 100%">
              <el-option v-for="item in comparatorOptions" :key="item.value" :label="item.label" :value="item.value" />
            </el-select>
          </el-form-item>
          <el-form-item :label="form.metric === 'LOAD' ? $t('阈值（负载）') : $t('阈值（%）')">
            <el-input-number v-model="form.threshold" :min="0" :max="form.metric === 'LOAD' ? 1000 : 100"
                             :step="1" style="width: 100%" />
          </el-form-item>
          <el-form-item :label="$t('告警级别')">
            <el-select v-model="form.level" style="width: 100%">
              <el-option v-for="item in levelOptions" :key="item.value" :label="item.label" :value="item.value" />
            </el-select>
          </el-form-item>
          <el-form-item :label="$t('静默时长（分钟）')">
            <el-input-number v-model="form.silenceMinutes" :min="0" :max="1440" :step="5" style="width: 100%" />
          </el-form-item>
          <el-form-item :label="$t('启用规则')">
            <el-switch v-model="form.enabled" />
          </el-form-item>
        </div>
        <el-form-item :label="$t('说明')">
          <el-input v-model="form.description" maxlength="255" show-word-limit :placeholder="$t('可选，说明规则用途')" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">{{ $t('取消') }}</el-button>
        <el-button type="primary" :loading="submitting" @click="submitRule">{{ editingId ? $t('保存') : $t('创建') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.alert-center { gap: var(--space-3); }
.alert-center.embedded .page-header { justify-content: flex-end; }
.alert-center :deep(.el-row + .el-row),
.alert-center :deep(.el-row) { margin-top: 0; }
.alert-center :deep(.el-col) { margin-bottom: var(--space-3); }
.alert-panel { padding: 0 var(--space-3) var(--space-3); }
.alert-tabs :deep(.el-tabs__header) { margin-bottom: var(--space-3); }
.filter-bar { margin-bottom: var(--space-2); }
.alert-table { width: 100%; }
.muted { font-size: var(--fs-xs); color: var(--text-faint); }
.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 var(--space-3);
}
@media (max-width: 700px) {
  .form-grid { grid-template-columns: 1fr; }
}
</style>
