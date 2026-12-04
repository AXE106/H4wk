<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { deleteHost, listGroups, pageHosts } from '@/api/host'
import StatusTag from '@/components/StatusTag.vue'
import { useWorkbenchStore } from '@/stores/workbench'
import { useUserStore } from '@/stores/user'
import type { GroupView, HostView } from '@/types'
import { t } from '@/i18n'

const workbench = useWorkbenchStore()
const userStore = useUserStore()
const loading = ref(false)
const rows = ref<HostView[]>([])
const groups = ref<GroupView[]>([])
const total = ref(0)
const pageNo = ref(1)
const pageSize = ref(20)
const keyword = ref('')
const groupId = ref<number | null>(null)
const status = ref<string>('')

async function loadData(): Promise<void> {
  loading.value = true
  try {
    const result = await pageHosts({
      keyword: keyword.value || undefined,
      groupId: groupId.value ?? undefined,
      status: status.value || undefined,
      page: pageNo.value - 1,
      size: pageSize.value
    })
    rows.value = result.content
    total.value = result.total
  } catch {
    // 错误由请求拦截器统一处理
  } finally {
    loading.value = false
  }
}

async function loadGroups(): Promise<void> {
  try {
    groups.value = await listGroups()
  } catch {
    // 忽略
  }
}

function openCreate(): void {
  workbench.requestQuickConnect()
}

function openEdit(row: HostView): void {
  workbench.selectHostContext(row, workbench.getPreferredSessionUuid(row.id))
  workbench.inspectorVisible = true
}

function openWorkbench(row: HostView): void {
  workbench.updateHostRecord(row)
  const sessionUuid = workbench.getPreferredSessionUuid(row.id)
  if (workbench.isHostUnavailable(row.id, sessionUuid)) {
    workbench.selectHostContext(row, sessionUuid)
    workbench.inspectorVisible = true
    return
  }
  const canOpenHostView = (['monitor', 'files', 'process', 'modules'] as const).some(kind => workbench.canOpen(kind)) ||
    (Boolean(sessionUuid) && workbench.canOpen('terminal'))
  if (canOpenHostView) {
    workbench.openHostWorkspace({ ...row, sessionUuid })
  } else if (userStore.can('session:view')) {
    workbench.selectHostContext(row, sessionUuid)
    workbench.openPage('sessions', { hostId: row.id, hostName: row.name })
  } else {
    workbench.selectHostContext(row, sessionUuid)
    workbench.inspectorVisible = true
  }
}

async function remove(row: HostView): Promise<void> {
  try {
    await ElMessageBox.confirm(
      t('确定删除主机“{name}”吗？关联的凭据和任务记录将无法恢复。', { name: row.name }),
      t('警告'),
      { type: 'warning' }
    )
    await deleteHost(row.id)
    workbench.removeHost(row.id)
    ElMessage.success(t('主机已删除'))
    workbench.refreshHostTree()
    await loadData()
  } catch {
    // 用户已取消
  }
}

function search(): void {
  workbench.setHostStatusFilter(
    status.value === 'ONLINE' || status.value === 'OFFLINE' || status.value === 'UNKNOWN' ? status.value : null
  )
  const pageWillChange = pageNo.value !== 1
  pageNo.value = 1
  // pageNo 的 watcher 会负责重置页码后的请求；当前已在第一页时才在此处请求。
  if (!pageWillChange) void loadData()
}

function applyRequestedStatus(statusValue: string | null): void {
  const nextStatus = statusValue || ''
  if (status.value === nextStatus) return
  status.value = nextStatus
  const pageWillChange = pageNo.value !== 1
  pageNo.value = 1
  if (!pageWillChange) void loadData()
}

watch(() => workbench.hostStatusFilter, applyRequestedStatus)
watch(() => workbench.hostTreeVersion, () => { void loadData(); void loadGroups() })
watch([pageNo, pageSize], () => loadData())
onMounted(() => {
  if (workbench.hostStatusFilter) status.value = workbench.hostStatusFilter
  void loadData()
  void loadGroups()
})
</script>

<template>
  <div class="page-container host-list">
    <div class="page-header">
      <div>
        <h2 class="page-title">{{ $t('主机管理') }}</h2>
      </div>
      <el-button v-if="userStore.can('host:edit')" type="primary" size="small" @click="openCreate()">
        <el-icon><Plus /></el-icon>{{ $t('添加主机') }}
      </el-button>
    </div>

    <div class="panel table-panel">
      <div class="toolbar">
        <el-input v-model="keyword" size="small" :placeholder="$t('名称 / IP / 标签')" clearable style="width: 230px" @keyup.enter="search" @clear="search" />
        <el-select v-model="groupId" size="small" :placeholder="$t('全部分组')" clearable style="width: 140px" @change="search">
          <el-option v-for="group in groups" :key="group.id" :label="group.name" :value="group.id" />
        </el-select>
        <el-select v-model="status" size="small" :placeholder="$t('全部状态')" clearable style="width: 120px" @change="search">
          <el-option :label="$t('在线')" value="ONLINE" />
          <el-option :label="$t('离线')" value="OFFLINE" />
          <el-option :label="$t('未检测')" value="UNKNOWN" />
        </el-select>
        <el-button size="small" @click="loadData"><el-icon><Refresh /></el-icon>{{ $t('刷新') }}</el-button>

      </div>

      <el-table
        v-loading="loading"
        :data="rows"
        size="small"
        style="width: 100%"
        @row-dblclick="openWorkbench"
      >
        <el-table-column prop="name" :label="$t('主机名称')" min-width="140">
          <template #default="{ row }">
            <span class="host-name">{{ row.name }}</span>
          </template>
        </el-table-column>
        <el-table-column :label="$t('地址')" min-width="170">
          <template #default="{ row }">
            <span class="mono">{{ row.hostname }}:{{ row.port }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="username" :label="$t('SSH 用户')" width="110" />
        <el-table-column :label="$t('分组')" width="110">
          <template #default="{ row }">{{ row.groupName || $t('未分组') }}</template>
        </el-table-column>
        <el-table-column prop="osType" :label="$t('系统')" width="96" />
        <el-table-column :label="$t('状态')" width="110">
          <template #default="{ row }"><StatusTag :status="row.status" /></template>
        </el-table-column>
        <el-table-column v-if="userStore.can('host:edit') || userStore.can('host:delete') || workbench.canOpen('monitor')" :label="$t('操作')" width="160" fixed="right">
          <template #default="{ row }">
            <el-button v-if="workbench.canOpen('monitor') || userStore.can('session:view')" link type="primary" size="small" @click="openWorkbench(row)">{{ $t('打开') }}</el-button>
            <el-button v-if="userStore.can('host:edit')" link size="small" @click="openEdit(row)">{{ $t('编辑') }}</el-button>
            <el-button v-if="userStore.can('host:delete')" link type="danger" size="small" @click="remove(row)">{{ $t('删除') }}</el-button>
          </template>
        </el-table-column>
        <template #empty><div class="empty">{{ $t('暂无主机，点击“添加主机”开始配置。') }}</div></template>
      </el-table>

      <div class="pagination">
        <el-pagination
          v-model:current-page="pageNo"
          v-model:page-size="pageSize"
          :page-sizes="[20, 50, 100]"
          :total="total"
          layout="total, sizes, prev, pager, next"
        />
      </div>
    </div>

  </div>
</template>

<style scoped>
.host-list { gap: var(--space-3); }
.toolbar { margin-bottom: var(--space-2); }
.host-name { color: var(--text-primary); font-weight: 600; }
.mono { font-family: var(--font-mono); color: var(--text-muted); }
</style>
