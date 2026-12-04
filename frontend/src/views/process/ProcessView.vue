<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listCredentials } from '@/api/credential'
import { processApi, serviceApi } from '@/api/operations'
import { t, localizeMessage } from '@/i18n'
import type { ProcessList, ServiceList, CredentialView } from '@/types'
import { useUserStore } from '@/stores/user'
import { useWorkbenchStore } from '@/stores/workbench'


const props = withDefaults(defineProps<{
  embedded?: boolean
  targetHostId?: number | null
  initialSubView?: 'process' | 'service'
}>(), {
  embedded: false,
  targetHostId: null,
  initialSubView: 'process'
})

const userStore = useUserStore()
const workbench = useWorkbenchStore()
const hosts = computed(() => Object.values(workbench.hostsById))
const credentials = ref<CredentialView[]>([])
const hostId = computed(() => props.targetHostId ?? workbench.selectedHostId)
const credentialId = ref<number | null>(null)
const activeTab = ref<'process' | 'service'>(workbench.processSubView)
const loading = ref(false)

const processes = ref<ProcessList>({ processes: [], hostName: '', total: 0 })
const services = ref<ServiceList>({ services: [], hostName: '', total: 0 })
const keyword = ref('')
const showAllServices = ref(false)
const showCredentialPicker = ref(false)



async function onHostChange(auto = false): Promise<void> {
  credentialId.value = null
  showCredentialPicker.value = false
  credentials.value = []
  if (!hostId.value) return
  try { credentials.value = await listCredentials(hostId.value) } catch { credentials.value = [] }
  if (auto) void onTabChange()
}

async function loadProcesses(): Promise<void> {
  if (!hostId.value) return
  loading.value = true
  try { processes.value = await processApi.list(hostId.value, credentialId.value, keyword.value) }
  catch { /* 由拦截器处理 */ }
  finally { loading.value = false }
}

async function loadServices(): Promise<void> {
  if (!hostId.value) return
  loading.value = true
  try { services.value = await serviceApi.list(hostId.value, credentialId.value, showAllServices.value) }
  catch { /* 由拦截器处理 */ }
  finally { loading.value = false }
}

async function onTabChange(): Promise<void> {
  if (activeTab.value === 'process') await loadProcesses()
  else await loadServices()
}

async function terminate(pid: number, command: string): Promise<void> {
  try {
    await ElMessageBox.confirm(
      t('确定终止进程 {pid}（{command}）吗？', { pid, command }),
      t('警告'),
      { type: 'warning' }
    )
    const r = await processApi.terminate(hostId.value!, pid, credentialId.value, 'TERM')
    ElMessage.success(localizeMessage(r.message))
    await loadProcesses()
  } catch { /* 已取消或由拦截器处理 */ }
}

async function serviceAction(name: string, action: string): Promise<void> {
  try {
    // 先算出动作的中文原文作为 key 的一部分，服务名通过占位符传入，不拼进 key
    const actionText = action === 'start' ? '启动' : action === 'stop' ? '停止' : '重启'
    await ElMessageBox.confirm(
      t(`确定${actionText}服务 {name} 吗？`, { name }),
      t('确认'),
      { type: 'warning' }
    )
    const r = await serviceApi.action(hostId.value!, name, credentialId.value, action)
    ElMessage.success(localizeMessage(r.message))
    await loadServices()
  } catch { /* 已取消或由拦截器处理 */ }
}

function serviceTagType(state: string): 'success' | 'danger' | 'warning' | 'info' {
  if (state === 'active') return 'success'
  if (state === 'failed' || state === 'inactive') return 'danger'
  if (state === 'activating') return 'warning'
  return 'info'
}

onMounted(async () => {
  activeTab.value = workbench.processSubView || props.initialSubView
  await onHostChange(true)
})

watch(() => workbench.processSubView, (value) => {
  if (value !== activeTab.value) { activeTab.value = value; void onTabChange() }
})
watch(activeTab, (value) => { workbench.processSubView = value })

function selectHost(id: number): void {
  const host = workbench.hostsById[id]
  workbench.selectHostContext(host || { id }, workbench.getPreferredSessionUuid(id))
}

watch(hostId, (id, previous) => {
  if (id && id !== previous) void onHostChange(true)
})
</script>

<template>
  <div class="page" :class="{ embedded }">
    <div class="page-header">
      <div v-if="!embedded">
        <h2 class="page-title">{{ $t('进程与服务') }}</h2>
      </div>
      <div class="header-actions">
        <el-select v-if="!embedded" :model-value="hostId" :placeholder="$t('请选择主机')" style="width: 180px" @change="selectHost">
          <el-option v-for="h in hosts" :key="h.id" :label="h.name" :value="h.id" />
        </el-select>
        <el-button link size="small" :disabled="!hostId" @click="showCredentialPicker = !showCredentialPicker">
          {{ showCredentialPicker ? $t('隐藏凭据') : $t('指定凭据') }}
        </el-button>
        <el-select v-if="showCredentialPicker" v-model="credentialId" :placeholder="$t('默认凭据')" clearable style="width: 170px">
          <el-option v-for="c in credentials" :key="c.id" :label="c.name" :value="c.id" />
        </el-select>
      </div>
    </div>

    <div class="panel table-panel">
      <el-tabs v-model="activeTab" @tab-change="onTabChange">
        <el-tab-pane :label="$t('进程管理')" name="process">
          <div class="toolbar">
            <el-input v-model="keyword" :placeholder="$t('按进程名或用户筛选')" clearable style="width: 240px" @keyup.enter="loadProcesses" />
            <el-button @click="loadProcesses"><el-icon><Search /></el-icon>{{ $t('搜索') }}</el-button>
            <el-button :loading="loading" @click="loadProcesses"><el-icon><Refresh /></el-icon>{{ $t('刷新') }}</el-button>
          </div>
          <el-table :data="processes.processes" v-loading="loading" style="width: 100%" max-height="520">
            <el-table-column prop="pid" label="PID" width="90" />
            <el-table-column prop="user" :label="$t('用户')" width="120" />
            <el-table-column label="CPU" width="100">
              <template #default="{ row }">{{ row.cpu.toFixed(1) }}%</template>
            </el-table-column>
            <el-table-column :label="$t('内存')" width="100">
              <template #default="{ row }">{{ row.mem.toFixed(1) }}%</template>
            </el-table-column>
            <el-table-column prop="command" :label="$t('命令')" min-width="240" />
            <el-table-column :label="$t('操作')" width="100" fixed="right">
              <template #default="{ row }">
                <el-button v-if="userStore.can('ops:process')" link type="danger" :disabled="row.pid <= 1" @click="terminate(row.pid, row.command)">{{ $t('终止') }}</el-button>
              </template>
            </el-table-column>
            <template #empty><div class="empty">{{ $t('暂无进程数据，请先选择主机') }}</div></template>
          </el-table>
        </el-tab-pane>

        <el-tab-pane v-if="userStore.can('ops:service')" :label="$t('服务管理')" name="service">
          <div class="toolbar">
            <el-checkbox v-model="showAllServices" @change="loadServices">{{ $t('显示全部服务') }}</el-checkbox>
            <el-button :loading="loading" @click="loadServices"><el-icon><Refresh /></el-icon>{{ $t('刷新') }}</el-button>
          </div>
          <el-table :data="services.services" v-loading="loading" style="width: 100%" max-height="520">
            <el-table-column prop="name" :label="$t('服务名称')" min-width="220" />
            <el-table-column :label="$t('状态')" width="120">
              <template #default="{ row }">
                <el-tag :type="serviceTagType(row.activeState)" size="small">{{ row.activeState }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="subState" :label="$t('子状态')" width="120" />
            <el-table-column prop="description" :label="$t('描述')" min-width="240" />
            <el-table-column :label="$t('操作')" width="220" fixed="right">
              <template #default="{ row }">
                <el-button v-if="userStore.can('ops:service')" link type="primary" :disabled="row.activeState === 'active'" @click="serviceAction(row.name, 'start')">{{ $t('启动') }}</el-button>
                <el-button v-if="userStore.can('ops:service')" link type="warning" @click="serviceAction(row.name, 'restart')">{{ $t('重启') }}</el-button>
                <el-button v-if="userStore.can('ops:service')" link type="danger" :disabled="row.activeState === 'inactive'" @click="serviceAction(row.name, 'stop')">{{ $t('停止') }}</el-button>
              </template>
            </el-table-column>
            <template #empty><div class="empty">{{ $t('暂无服务数据，请先选择主机') }}</div></template>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </div>
  </div>
</template>

<style scoped>
.page.embedded .page-header { flex-wrap: wrap; gap: var(--space-2); justify-content: flex-end; }
.table-panel { padding: var(--space-2) var(--space-3) var(--space-3); }
.toolbar { gap: var(--space-2); margin-bottom: var(--space-3); }
</style>
