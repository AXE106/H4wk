<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { taskApi } from '@/api/task'
import { moduleApi } from '@/api/operations'
import { templateApi } from '@/api/template'
import { pageHosts } from '@/api/host'
import { listCredentials } from '@/api/credential'
import SearchFilterBar from '@/components/SearchFilterBar.vue'
import StatusTag from '@/components/StatusTag.vue'
import EmptyState from '@/components/EmptyState.vue'
import { useUserStore } from '@/stores/user'
import type {
  BatchProgress, BatchSubmitRequest, CredentialView, HostView,
  ModuleView, TaskDetail, TaskView
} from '@/types'
import { t, localizeMessage } from '@/i18n'

const userStore = useUserStore()
const MAX_HOSTS = 20
const canCreateBatch = computed(() =>
  userStore.can('task:run') && userStore.can('ops:monitor') && userStore.can('host:view') && userStore.can('credential:view')
)
const tasks = ref<TaskView[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)
const statusFilter = ref('')
const moduleFilter = ref('')
const keyword = ref('')
const loading = ref(false)
const detailLoading = ref(false)
const autoRefresh = ref(true)
const dialogVisible = ref(false)
const submitting = ref(false)
const modules = ref<ModuleView[]>([])
const hosts = ref<HostView[]>([])
const credentials = ref<CredentialView[]>([])
const selected = ref<TaskView | null>(null)
const detail = ref<TaskDetail | null>(null)
const activeBatch = ref('')
const progress = ref<BatchProgress | null>(null)
const saveAsTemplate = ref(false)
const templateName = ref('')
const advancedExpanded = ref<string[]>([])
const form = reactive<BatchSubmitRequest>({
  moduleCode: '', hostIds: [], credentialId: null, params: {}
})

const props = withDefaults(defineProps<{
  embedded?: boolean
  targetHostId?: number | null
}>(), {
  embedded: false,
  targetHostId: null
})

const selectedModule = computed(() => modules.value.find(m => m.code === form.moduleCode) || null)

const statusOptions = computed(() => [
  { value: 'PENDING', label: t('排队中') },
  { value: 'RUNNING', label: t('执行中') },
  { value: 'SUCCESS', label: t('成功') },
  { value: 'FAILED', label: t('失败') },
  { value: 'CANCELLED', label: t('已取消') }
])

const progressPercent = computed(() => {
  if (!progress.value || !progress.value.total) return 0
  const p = progress.value
  return Math.round((p.success + p.failed + p.cancelled) * 100 / p.total)
})

const outputText = computed(() => {
  if (!detail.value) return ''
  if (detail.value.errorMessage) return localizeMessage(detail.value.errorMessage)
  return formatResult(detail.value.resultJson) || t('（任务无输出）')
})

let timer: number | undefined
let selectionTimer: number | undefined
let inFlight = false
let selectionRefreshInFlight = false
let credentialLookupId = 0
let disposed = false

function statusLabel(status: string): string {
  return statusOptions.value.find(item => item.value === status)?.label || status
}

function formatResult(json: string | null): string {
  if (!json) return ''
  try {
    const value: unknown = JSON.parse(json)
    if (typeof value === 'string') return value
    return JSON.stringify(value, null, 2)
  } catch {
    return json
  }
}

function durationText(ms: number | null): string {
  if (ms == null) return '-'
  return ms < 1000 ? `${ms} ms` : `${(ms / 1000).toFixed(1)} s`
}

function formatTime(value: string | null): string {
  return value ? new Date(value).toLocaleString() : '-'
}

function resetForm(): void {
  form.moduleCode = ''
  form.hostIds = []
  form.credentialId = null
  form.params = {}
  credentials.value = []
  saveAsTemplate.value = false
  templateName.value = ''
  advancedExpanded.value = []
}

async function loadBase(): Promise<void> {
  if (!canCreateBatch.value) return
  try {
    const [moduleList, hostPage] = await Promise.all([
      moduleApi.list(), pageHosts({ page: 0, size: 200 })
    ])
    if (disposed) return
    modules.value = moduleList
    hosts.value = hostPage.content
  } catch {
    // 错误由请求拦截器统一处理
  }
}

async function loadTasks(includeSelection = true, silent = false): Promise<void> {
  if (inFlight) return
  inFlight = true
  if (!silent) loading.value = true
  try {
    const data = await taskApi.list({
      status: statusFilter.value || undefined,
      moduleCode: moduleFilter.value || undefined,
      keyword: keyword.value || undefined,
      page: page.value - 1,
      size: pageSize.value
    })
    if (disposed) return
    tasks.value = data.content
    total.value = data.total

    if (includeSelection) await refreshSelection()
  } catch {
    // 错误由请求拦截器统一处理
  } finally {
    inFlight = false
    if (!silent) loading.value = false
  }
}

async function refreshSelection(): Promise<void> {
  if (selectionRefreshInFlight || disposed) return
  const selectedId = selected.value?.id
  const batchId = activeBatch.value
  if (!selectedId && !batchId) return
  selectionRefreshInFlight = true
  try {
    const [freshDetail, freshProgress] = await Promise.all([
      selectedId ? taskApi.detail(selectedId).catch(() => null) : Promise.resolve(null),
      batchId ? taskApi.progress(batchId).catch(() => null) : Promise.resolve(null)
    ])
    if (disposed) return
    if (selectedId && selected.value?.id === selectedId && freshDetail) detail.value = freshDetail
    if (batchId && activeBatch.value === batchId && freshProgress) progress.value = freshProgress
  } finally {
    selectionRefreshInFlight = false
  }
}



function onFilterChange(): void {
  page.value = 1
  void loadTasks()
}

function rowClass({ row }: { row: TaskView }): string {
  return row.status === 'FAILED' ? 'task-row-failed' : ''
}

async function openCreate(): Promise<void> {
  resetForm()
  if (props.targetHostId) form.hostIds = [props.targetHostId]
  dialogVisible.value = true
}

watch(() => form.hostIds, async (ids) => {
  const lookupId = ++credentialLookupId
  form.credentialId = null
  credentials.value = []
  if (ids.length !== 1) return
  try {
    const items = await listCredentials(ids[0])
    if (lookupId === credentialLookupId && form.hostIds.length === 1 && form.hostIds[0] === ids[0]) {
      credentials.value = items
    }
  } catch {
    if (lookupId === credentialLookupId) credentials.value = []
  }
})

async function submitBatch(): Promise<void> {
  if (!form.moduleCode) {
    ElMessage.warning(t('请选择运维模块'))
    return
  }
  if (!form.hostIds.length) {
    ElMessage.warning(t('请至少选择一台主机'))
    return
  }
  if (form.hostIds.length > MAX_HOSTS) {
    ElMessage.warning(t('单次任务最多选择 {max} 台主机', { max: MAX_HOSTS }))
    return
  }
  if (saveAsTemplate.value && !templateName.value.trim()) {
    ElMessage.warning(t('请输入模板名称'))
    return
  }
  submitting.value = true
  try {
    const result = await taskApi.submit({
      moduleCode: form.moduleCode,
      hostIds: [...form.hostIds],
      credentialId: form.credentialId,
      params: { ...form.params }
    })
    if (saveAsTemplate.value) {
      try {
        await templateApi.create({
          name: templateName.value.trim(),
          moduleCode: form.moduleCode,
          hostIds: [...form.hostIds],
          params: { ...form.params },
          description: selectedModule.value?.description
        })
        ElMessage.success(t('任务已提交，并保存为模板'))
      } catch {
        ElMessage.warning(t('任务已提交，但模板保存失败'))
      }
    }
    dialogVisible.value = false
    activeBatch.value = result.batchId
    ElMessage.success(t('已提交 {total} 个任务，可在进度面板查看执行状态', { total: result.total }))
    page.value = 1
    await loadTasks()
  } catch {
    // 错误由请求拦截器统一处理
  } finally {
    submitting.value = false
  }
}

async function viewDetail(row: TaskView): Promise<void> {
  selected.value = row
  detailLoading.value = true
  try {
    detail.value = await taskApi.detail(row.id)
  } catch {
    detail.value = null
  } finally {
    detailLoading.value = false
  }
}

async function cancelTask(row: TaskView): Promise<void> {
  try {
    await ElMessageBox.confirm(t('确定取消任务 {id} 吗？', { id: row.taskUuid.slice(0, 8) }), t('取消任务'), { type: 'warning' })
    await taskApi.cancel(row.id)
    ElMessage.success(t('任务已取消'))
    await loadTasks()
  } catch {
    // 已取消或由拦截器处理
  }
}

async function removeTask(row: TaskView): Promise<void> {
  try {
    await ElMessageBox.confirm(t('确定删除该任务记录吗？此操作不可恢复。'), t('删除记录'), { type: 'warning' })
    await taskApi.remove(row.id)
    if (selected.value?.id === row.id) {
      selected.value = null
      detail.value = null
    }
    ElMessage.success(t('任务记录已删除'))
    await loadTasks()
  } catch {
    // 已取消或由拦截器处理
  }
}

onMounted(() => {
  void loadBase()
  void loadTasks()
  timer = window.setInterval(() => {
    if (autoRefresh.value && !dialogVisible.value) void loadTasks(false, true)
  }, 4000)
  selectionTimer = window.setInterval(() => {
    if (autoRefresh.value && !dialogVisible.value) void refreshSelection()
  }, 12000)
})
onBeforeUnmount(() => {
  disposed = true
  if (timer) window.clearInterval(timer)
  if (selectionTimer) window.clearInterval(selectionTimer)
})
</script>

<template>
  <div class="page task-center" :class="{ embedded }">
    <div class="page-header">
      <div v-if="!embedded">
        <h2 class="page-title">{{ $t('任务中心') }}</h2>
      </div>
      <el-button v-if="canCreateBatch" type="primary" @click="openCreate">
        <el-icon><Plus /></el-icon>{{ $t('新建批量任务') }}
      </el-button>
    </div>

    <div v-if="progress" class="panel batch-progress">
      <div class="batch-head">
        <strong>{{ $t('批次 {id}', { id: progress.batchId.slice(0, 10) }) }}</strong>
        <span>{{ $t('共 {n} 个任务', { n: progress.total }) }}</span>
      </div>
      <el-progress :percentage="progressPercent" :stroke-width="10" />
      <div class="batch-stats">
        <span class="stat-success">{{ $t('成功 {n}', { n: progress.success }) }}</span>
        <span class="stat-warning">{{ $t('执行中 {running} · 排队 {pending}', { running: progress.running, pending: progress.pending }) }}</span>
        <span class="stat-danger">{{ $t('失败 {failed} · 已取消 {cancelled}', { failed: progress.failed, cancelled: progress.cancelled }) }}</span>
        <span v-if="progress.finished" class="stat-success">{{ $t('批次已完成') }}</span>
      </div>
    </div>

    <div class="workspace" :class="{ 'has-output': Boolean(selected) }">
      <div class="panel task-panel">
        <div class="panel-header">
          <div class="panel-title">{{ $t('任务列表') }}</div>
          <div class="toolbar">
            <el-select v-model="statusFilter" :placeholder="$t('全部状态')" clearable style="width: 120px" @change="onFilterChange">
              <el-option v-for="item in statusOptions" :key="item.value" :label="item.label" :value="item.value" />
            </el-select>
            <el-select v-model="moduleFilter" :placeholder="$t('全部模块')" clearable style="width: 150px" @change="onFilterChange">
              <el-option v-for="m in modules" :key="m.code" :label="m.name" :value="m.code" />
            </el-select>
            <SearchFilterBar v-model="keyword" :placeholder="$t('搜索主机/模块/操作人/ID')" @search="onFilterChange" />
            <el-switch v-model="autoRefresh" :active-text="$t('自动刷新')" />
            <el-button :loading="loading" @click="() => loadTasks()">
              <el-icon><Refresh /></el-icon>{{ $t('刷新') }}
            </el-button>
          </div>
        </div>

        <el-table
          :data="tasks"
          v-loading="loading"
          highlight-current-row
          :row-class-name="rowClass"
          class="task-table"
          @row-click="viewDetail"
        >
          <el-table-column prop="taskUuid" :label="$t('任务 ID')" width="110">
            <template #default="{ row }"><code>{{ row.taskUuid.slice(0, 8) }}</code></template>
          </el-table-column>
          <el-table-column prop="moduleName" :label="$t('模块')" min-width="130" />
          <el-table-column prop="hostName" :label="$t('主机')" min-width="130" />
          <el-table-column :label="$t('状态')" width="100">
            <template #default="{ row }"><StatusTag :status="row.status" :label="statusLabel(row.status)" /></template>
          </el-table-column>
          <el-table-column prop="operator" :label="$t('操作人')" width="110" />
          <el-table-column :label="$t('开始时间')" width="165">
            <template #default="{ row }">{{ formatTime(row.startedAt) }}</template>
          </el-table-column>
          <el-table-column :label="$t('耗时')" width="90">
            <template #default="{ row }">{{ durationText(row.durationMs) }}</template>
          </el-table-column>
          <el-table-column :label="$t('结果摘要')" min-width="180">
            <template #default="{ row }">
              <span class="result-summary">{{ $localizeMessage(row.errorMessage || row.resultPreview) || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column :label="$t('操作')" width="130" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" @click.stop="viewDetail(row)">{{ $t('详情') }}</el-button>
              <el-button v-if="userStore.can('task:cancel') && row.status === 'PENDING'" link type="warning" @click.stop="cancelTask(row)">{{ $t('取消') }}</el-button>
              <el-button v-if="userStore.can('task:cancel') && row.status !== 'PENDING' && row.status !== 'RUNNING'" link type="danger" @click.stop="removeTask(row)">{{ $t('删除') }}</el-button>
            </template>
          </el-table-column>
          <template #empty>
            <EmptyState icon="List" :title="$t('暂无任务记录')" :description="$t('点击「新建批量任务」开始下发')" />
          </template>
        </el-table>

        <el-pagination
          v-model:current-page="page"
          v-model:page-size="pageSize"
          :total="total"
          :page-sizes="[20, 50, 100]"
          layout="total, sizes, prev, pager, next"
          class="pagination"
          @current-change="() => loadTasks()"
          @size-change="onFilterChange"
        />
      </div>

      <div v-if="selected" class="panel output-panel">
        <div class="output-header">
          <div class="panel-title">{{ $t('任务输出') }}</div>
          <div v-if="detail" class="output-meta">
            {{ detail.moduleName }} · {{ detail.hostName }} · {{ statusLabel(detail.status) }}
          </div>
        </div>
        <pre v-if="detail" v-loading="detailLoading" class="output-body">{{ outputText }}</pre>
        <div v-else class="output-empty">
          <el-icon :size="36"><Document /></el-icon>
          <p>{{ $t('点击左侧任务查看完整输出') }}</p>
        </div>
      </div>
    </div>

    <el-dialog v-model="dialogVisible" :title="$t('新建批量任务')" width="880px">
      <el-form label-position="top">
        <el-form-item :label="$t('运维模块')">
          <el-select v-model="form.moduleCode" :placeholder="$t('请选择模块')" style="width: 100%">
            <el-option v-for="m in modules" :key="m.code" :label="`${m.name}（${m.code}）`" :value="m.code" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$t('目标主机（可多选，单次最多 {max} 台，已选 {n}）', { max: MAX_HOSTS, n: form.hostIds.length })">
          <el-select v-model="form.hostIds" multiple filterable collapse-tags collapse-tags-tooltip
                     :multiple-limit="MAX_HOSTS" :placeholder="$t('请选择主机')" style="width: 100%">
            <el-option v-for="h in hosts" :key="h.id" :label="h.name" :value="h.id">
              <span>{{ h.name }}</span>
              <span class="option-hint">{{ h.hostname }}:{{ h.port }}</span>
            </el-option>
          </el-select>
        </el-form-item>
        <el-form-item :label="$t('认证凭据（仅单主机时可指定，留空使用默认凭据）')">
          <el-select v-model="form.credentialId" :placeholder="$t('默认凭据')" clearable
                     :disabled="form.hostIds.length !== 1" style="width: 100%">
            <el-option v-for="c in credentials" :key="c.id" :label="`${c.name} (${c.username})`" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item v-for="param in selectedModule?.parameters || []" :key="param" :label="param">
          <el-input v-model="form.params[param]" :placeholder="$t('请输入 {param}', { param })" />
        </el-form-item>
        <el-alert v-if="selectedModule" type="info" :closable="false" show-icon
                  :title="$t('{desc} · 风险等级：{level}', { desc: selectedModule.description, level: selectedModule.riskLevel })" />
        <el-collapse v-model="advancedExpanded" class="advanced-options">
          <el-collapse-item :title="$t('高级选项')" name="advanced">
            <el-form-item class="template-save-item">
              <el-checkbox v-model="saveAsTemplate">{{ $t('保存为任务模板') }}</el-checkbox>
              <el-input v-if="saveAsTemplate" v-model="templateName" maxlength="128" show-word-limit
                        :placeholder="$t('模板名称，例如：每日磁盘巡检')" class="template-name-input" />
            </el-form-item>
          </el-collapse-item>
        </el-collapse>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">{{ $t('取消') }}</el-button>
        <el-button type="primary" :loading="submitting" @click="submitBatch">{{ $t('提交任务') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.batch-progress {
  padding: var(--space-3);
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
}
.batch-head {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  font-size: var(--fs-md);
  color: var(--text-muted);
}
.batch-stats {
  display: flex;
  gap: var(--space-4);
  flex-wrap: wrap;
  font-size: var(--fs-sm);
  color: var(--text-muted);
}
.stat-success { color: var(--success); }
.stat-warning { color: var(--warning); }
.stat-danger { color: var(--danger); }

.workspace {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: var(--space-3);
  align-items: start;
}
.workspace.has-output { grid-template-columns: minmax(0, 1fr) 360px; }
.page.embedded { container-type: inline-size; }
.page.embedded .page-header { justify-content: flex-end; flex-wrap: wrap; gap: var(--space-2); }
.page.embedded .workspace.has-output { grid-template-columns: minmax(0, 1fr) 320px; }
@container (max-width: 980px) {
  .workspace, .workspace.has-output { grid-template-columns: 1fr; }
  .output-panel { height: 300px; }
}
.task-panel {
  min-width: 0;
  overflow: hidden;
}
.task-table { width: 100%; }
.result-summary {
  display: block;
  max-width: 240px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--text-muted);
}
code {
  font-family: var(--font-mono);
  color: var(--brand);
}
:deep(.task-row-failed) {
  --el-table-tr-bg-color: var(--danger-soft);
}

.output-panel {
  height: 480px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.output-header {
  padding: var(--space-3);
  border-bottom: 1px solid var(--border-light);
}
.output-meta {
  margin-top: var(--space-1);
  font-size: var(--fs-sm);
  color: var(--text-muted);
}
.output-body {
  flex: 1;
  margin: 0;
  padding: var(--space-3);
  background: var(--app-bg);
  color: var(--text-regular);
  font-family: var(--font-mono);
  font-size: var(--fs-sm);
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-all;
  overflow: auto;
}
.output-empty {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--space-2);
  color: var(--text-faint);
  font-size: var(--fs-md);
}
.option-hint {
  float: right;
  color: var(--text-faint);
  font-size: var(--fs-xs);
}
.advanced-options { margin-top: var(--space-2); border-top: 1px solid var(--border-light); }
.template-save-item {
  margin-top: var(--space-3);
  display: flex;
  align-items: center;
  gap: var(--space-3);
}
.template-save-item :deep(.el-form-item__content) {
  display: flex;
  align-items: center;
  gap: var(--space-3);
}
.template-name-input {
  max-width: 300px;
}
@media (max-width: 1200px) {
  .workspace, .workspace.has-output { grid-template-columns: 1fr; }
  .output-panel { height: 340px; }
}
</style>
