<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { templateApi } from '@/api/template'
import { moduleApi } from '@/api/operations'
import { pageHosts } from '@/api/host'
import EmptyState from '@/components/EmptyState.vue'
import { useWorkbenchStore } from '@/stores/workbench'
import { useUserStore } from '@/stores/user'
import type { HostView, ModuleView, TaskTemplateView } from '@/types'
import { t } from '@/i18n'

const workbench = useWorkbenchStore()
const userStore = useUserStore()
const MAX_HOSTS = 20
const canManageWithSelectors = computed(() =>
  userStore.can('template:manage') && userStore.can('host:view') && userStore.can('ops:monitor')
)
const templates = ref<TaskTemplateView[]>([])
const modules = ref<ModuleView[]>([])
const hosts = ref<HostView[]>([])
const loading = ref(false)
const submitting = ref(false)
const runningId = ref<number | null>(null)
const dialogVisible = ref(false)
const editingId = ref<number | null>(null)

const form = reactive({
  name: '',
  moduleCode: '',
  hostIds: [] as number[],
  params: {} as Record<string, string>,
  description: ''
})

const selectedModule = computed(() => modules.value.find(m => m.code === form.moduleCode) || null)
const dialogTitle = computed(() => (editingId.value ? t('编辑任务模板') : t('新建任务模板')))

function formatTime(value: string | null): string {
  return value ? new Date(value).toLocaleString() : '-'
}

function paramsText(template: TaskTemplateView): string {
  const entries = Object.entries(template.params || {})
  if (!entries.length) return '-'
  return entries.map(([key, value]) => `${key}=${value}`).join(' · ')
}

async function load(): Promise<void> {
  loading.value = true
  try {
    const templateList = await templateApi.list()
    templates.value = templateList
    if (userStore.can('ops:monitor')) modules.value = await moduleApi.list()
    if (userStore.can('host:view')) {
      const hostPage = await pageHosts({ page: 0, size: 200 })
      hosts.value = hostPage.content
    }
  } catch {
    // 错误由请求拦截器统一处理
  } finally {
    loading.value = false
  }
}

function resetForm(): void {
  editingId.value = null
  form.name = ''
  form.moduleCode = ''
  form.hostIds = []
  form.params = {}
  form.description = ''
}

function openCreate(): void {
  resetForm()
  dialogVisible.value = true
}

function openEdit(template: TaskTemplateView): void {
  editingId.value = template.id
  form.name = template.name
  form.moduleCode = template.moduleCode
  form.hostIds = [...template.hostIds]
  form.params = { ...template.params }
  form.description = template.description || ''
  dialogVisible.value = true
}

function onModuleChange(): void {
  form.params = {}
}

async function submit(): Promise<void> {
  if (!form.name.trim()) {
    ElMessage.warning(t('请输入模板名称'))
    return
  }
  if (!form.moduleCode) {
    ElMessage.warning(t('请选择运维模块'))
    return
  }
  if (!form.hostIds.length) {
    ElMessage.warning(t('请至少选择一台主机'))
    return
  }
  if (form.hostIds.length > MAX_HOSTS) {
    ElMessage.warning(t('目标主机最多 {max} 台', { max: MAX_HOSTS }))
    return
  }
  submitting.value = true
  try {
    const payload = {
      name: form.name.trim(),
      moduleCode: form.moduleCode,
      hostIds: [...form.hostIds],
      params: { ...form.params },
      description: form.description || undefined
    }
    if (editingId.value) {
      await templateApi.update(editingId.value, payload)
      ElMessage.success(t('模板已更新'))
    } else {
      await templateApi.create(payload)
      ElMessage.success(t('模板已创建'))
    }
    dialogVisible.value = false
    await load()
  } catch {
    // 错误由请求拦截器统一处理
  } finally {
    submitting.value = false
  }
}

async function runTemplate(template: TaskTemplateView): Promise<void> {
  try {
    const riskLevel = modules.value.find(module => module.code === template.moduleCode)?.riskLevel
    if (riskLevel !== 'LOW') {
      await ElMessageBox.confirm(
        t('将向 {n} 台主机下发「{module}」，确定执行吗？', { n: template.hostIds.length, module: template.moduleName || template.moduleCode }),
        t('运行任务模板'),
        { type: 'info' }
      )
    }
    runningId.value = template.id
    const result = await templateApi.run(template.id)
    ElMessage.success(t('已提交 {total} 个任务，批次 {batch}', { total: result.total, batch: result.batchId.slice(0, 8) }))
    workbench.openPage('tasks')
  } catch {
    // 用户取消或由拦截器处理
  } finally {
    runningId.value = null
  }
}

async function removeTemplate(template: TaskTemplateView): Promise<void> {
  try {
    await ElMessageBox.confirm(t('确定删除模板「{name}」吗？', { name: template.name }), t('删除模板'), { type: 'warning' })
    await templateApi.remove(template.id)
    ElMessage.success(t('模板已删除'))
    await load()
  } catch {
    // 用户取消或由拦截器处理
  }
}

onMounted(load)
</script>

<template>
  <div class="page template-page">
    <div class="page-header">
      <div>
        <h2 class="page-title">{{ $t('任务模板') }}</h2>
      </div>
      <div class="toolbar">
        <el-button :loading="loading" @click="load">
          <el-icon><Refresh /></el-icon>{{ $t('刷新') }}
        </el-button>
        <el-button v-if="canManageWithSelectors" type="primary" @click="openCreate">
          <el-icon><Plus /></el-icon>{{ $t('新建模板') }}
        </el-button>
      </div>
    </div>

    <div class="panel template-panel">
      <el-table :data="templates" v-loading="loading" class="template-table">
        <el-table-column prop="name" :label="$t('模板名称')" min-width="170" />
        <el-table-column :label="$t('运维模块')" min-width="150">
          <template #default="{ row }">
            <span class="module-summary" :title="row.moduleCode">
              <span>{{ row.moduleName || row.moduleCode }}</span>
              <code v-if="row.moduleName">{{ row.moduleCode }}</code>
            </span>
          </template>
        </el-table-column>
        <el-table-column :label="$t('目标主机')" min-width="200">
          <template #default="{ row }">
            <span class="host-summary" :title="row.hostNames.join('、')">
              {{ row.hostNames.slice(0, 2).join('、') || '-' }}<span v-if="row.hostNames.length > 2" class="muted"> +{{ row.hostNames.length - 2 }}</span>
            </span>
          </template>
        </el-table-column>
        <el-table-column :label="$t('参数')" min-width="170">
          <template #default="{ row }"><span class="params-text">{{ paramsText(row) }}</span></template>
        </el-table-column>
        <el-table-column prop="description" :label="$t('说明')" min-width="150">
          <template #default="{ row }"><span class="muted">{{ row.description || '-' }}</span></template>
        </el-table-column>
        <el-table-column :label="$t('更新时间')" width="165">
          <template #default="{ row }">{{ formatTime(row.updatedAt) }}</template>
        </el-table-column>
        <el-table-column :label="$t('操作')" width="180" fixed="right">
          <template #default="{ row }">
            <el-button v-if="userStore.can('task:run')" link type="primary" :loading="runningId === row.id" @click="runTemplate(row)">{{ $t('运行') }}</el-button>
            <el-button v-if="canManageWithSelectors" link type="primary" @click="openEdit(row)">{{ $t('编辑') }}</el-button>
            <el-button v-if="userStore.can('template:manage')" link type="danger" @click="removeTemplate(row)">{{ $t('删除') }}</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <EmptyState icon="Tickets" :title="$t('暂无任务模板')"
                      :description="$t('创建模板后，可在任务中心或此处一键批量下发')" />
        </template>
      </el-table>
    </div>

    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="720px">
      <el-form label-position="top">
        <el-form-item :label="$t('模板名称')">
          <el-input v-model="form.name" maxlength="128" show-word-limit :placeholder="$t('例如：每日磁盘巡检')" />
        </el-form-item>
        <el-form-item :label="$t('运维模块')">
          <el-select v-model="form.moduleCode" :placeholder="$t('请选择模块')" style="width: 100%" @change="onModuleChange">
            <el-option v-for="m in modules" :key="m.code" :label="`${m.name}（${m.code}）`" :value="m.code" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$t('目标主机（最多 {max} 台，已选 {n}）', { max: MAX_HOSTS, n: form.hostIds.length })">
          <el-select v-model="form.hostIds" multiple filterable collapse-tags collapse-tags-tooltip
                     :multiple-limit="MAX_HOSTS" :placeholder="$t('请选择主机')" style="width: 100%">
            <el-option v-for="h in hosts" :key="h.id" :label="h.name" :value="h.id">
              <span>{{ h.name }}</span>
              <span class="option-hint">{{ h.hostname }}:{{ h.port }}</span>
            </el-option>
          </el-select>
        </el-form-item>
        <el-form-item v-for="param in selectedModule?.parameters || []" :key="param" :label="param">
          <el-input v-model="form.params[param]" :placeholder="$t('请输入 {param}', { param })" />
        </el-form-item>
        <el-form-item :label="$t('说明')">
          <el-input v-model="form.description" maxlength="255" show-word-limit :placeholder="$t('可选，说明模板用途')" />
        </el-form-item>
        <el-alert v-if="selectedModule" type="info" :closable="false" show-icon
                  :title="$t('{desc} · 风险等级：{level}', { desc: selectedModule.description, level: selectedModule.riskLevel })" />
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">{{ $t('取消') }}</el-button>
        <el-button type="primary" :loading="submitting" @click="submit">{{ editingId ? $t('保存') : $t('创建') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.template-panel {
  padding: var(--space-2) var(--space-3) var(--space-3);
}
.template-table {
  width: 100%;
}
.module-summary { display: inline-flex; align-items: baseline; gap: 7px; min-width: 0; white-space: nowrap; }
.module-summary code { color: var(--text-faint); font-size: var(--fs-xs); }
.host-summary { display: block; max-width: 100%; overflow: hidden; color: var(--text-regular); font-size: var(--fs-sm); text-overflow: ellipsis; white-space: nowrap; }
.params-text {
  font-size: var(--fs-sm);
  color: var(--text-muted);
  word-break: break-all;
}
.muted {
  font-size: var(--fs-xs);
  color: var(--text-faint);
}
.option-hint {
  float: right;
  color: var(--text-faint);
  font-size: var(--fs-xs);
}
</style>
