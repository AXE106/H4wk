<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { listCredentials } from '@/api/credential'
import { moduleApi } from '@/api/operations'
import { t, localizeMessage } from '@/i18n'
import type { CredentialView, ModuleView, ModuleRunResult } from '@/types'
import { useUserStore } from '@/stores/user'
import { useWorkbenchStore } from '@/stores/workbench'


const props = withDefaults(defineProps<{
  embedded?: boolean
  targetHostId?: number | null
}>(), {
  embedded: false,
  targetHostId: null
})

const userStore = useUserStore()
const workbench = useWorkbenchStore()
const modules = ref<ModuleView[]>([])
const hosts = computed(() => Object.values(workbench.hostsById))
const credentials = ref<CredentialView[]>([])
const hostId = computed(() => props.targetHostId ?? workbench.selectedHostId)
const credentialId = ref<number | null>(null)
const selected = ref<ModuleView | null>(null)
const result = ref<ModuleRunResult | null>(null)
const running = ref<string | null>(null)
const params = reactive<Record<string, string>>({})


const dialogVisible = computed({
  get: () => selected.value !== null,
  set: (v: boolean) => { if (!v) selected.value = null }
})

async function load(): Promise<void> {
  try {
    modules.value = await moduleApi.list()
    // Host inventory and target context are owned by the workbench store.
  } catch { /* 由拦截器处理 */ }
}

async function onHostChange(): Promise<void> {
  selected.value = null
  result.value = null
  credentialId.value = null
  credentials.value = []
  if (!hostId.value) return
  try { credentials.value = await listCredentials(hostId.value) } catch { credentials.value = [] }
}

function openModule(m: ModuleView): void {
  if (!hostId.value) {
    ElMessage.warning(t('请先选择主机'))
    return
  }
  selected.value = m
  result.value = null
  Object.keys(params).forEach(key => delete params[key])
}

async function run(): Promise<void> {
  if (!selected.value || !hostId.value) return
  running.value = selected.value.code
  try {
    result.value = await moduleApi.run(selected.value.code, hostId.value, credentialId.value, { ...params })
    ElMessage.success(t('模块执行完成'))
  } catch { /* 由拦截器处理 */ }
  finally { running.value = null }
}

function resultText(): string {
  if (!result.value) return ''
  const r = result.value.result
  if (typeof r === 'string') return localizeMessage(r)
  return JSON.stringify(r, null, 2)
}


function selectHost(id: number): void {
  const host = workbench.hostsById[id]
  workbench.selectHostContext(host || { id }, workbench.getPreferredSessionUuid(id))
}

watch(hostId, (id, previous) => {
  if (id && id !== previous) void onHostChange()
})

onMounted(async () => {
  await load()
  if (hostId.value) await onHostChange()
})
</script>

<template>
  <div class="page" :class="{ embedded }">
    <div class="page-header">
      <div v-if="!embedded">
        <h2 class="page-title">{{ $t('模块中心') }}</h2>
        <p class="page-subtitle">{{ $t('统一调用内置的低风险只读运维模块，模块通过注册表机制管理') }}</p>
      </div>
      <div class="header-actions">
        <el-select v-if="!embedded" :model-value="hostId" :placeholder="$t('请选择主机')" style="width: 180px" @change="selectHost">
          <el-option v-for="h in hosts" :key="h.id" :label="h.name" :value="h.id" />
        </el-select>
        <el-select v-model="credentialId" :placeholder="$t('默认凭据')" clearable style="width: 160px">
          <el-option v-for="c in credentials" :key="c.id" :label="c.name" :value="c.id" />
        </el-select>
      </div>
    </div>

    <div class="module-grid">
      <div v-for="m in modules" :key="m.code" class="panel module-card" @click="openModule(m)">
        <div class="module-head">
          <el-icon :size="22" class="module-icon"><Grid /></el-icon>
          <span class="risk-label" :class="`risk-${m.riskLevel.toLowerCase()}`">{{ m.riskLevel }}</span>
        </div>
        <h3>{{ $localizeMessage(m.name) }}</h3>
        <div class="module-meta">{{ m.code }}<span v-if="m.supportedOs"> · {{ m.supportedOs }}</span></div>
      </div>
    </div>

    <el-drawer v-model="dialogVisible" :title="$localizeMessage(selected?.name) || $t('运维模块')" size="520px" direction="rtl">
      <template v-if="selected">
        <div class="drawer-context">
          <span>{{ hosts.find(h => h.id === hostId)?.name || '-' }}</span>
          <span class="risk-label" :class="`risk-${selected.riskLevel.toLowerCase()}`">{{ selected.riskLevel }}</span>
        </div>
        <p class="drawer-description">{{ $localizeMessage(selected.description) }}</p>
        <el-form v-if="selected.parameters.length" label-position="top" class="param-form">
          <el-form-item v-for="param in selected.parameters" :key="param" :label="$localizeMessage(param)">
            <el-input v-model="params[param]" :placeholder="$t('请输入 {param}', { param: $localizeMessage(param) })" />
          </el-form-item>
        </el-form>
        <el-button v-if="userStore.can('ssh:connect')" type="primary" class="run-btn" :loading="running === selected.code" @click="run">
          <el-icon><CaretRight /></el-icon>{{ $t('执行模块') }}
        </el-button>
        <div v-if="result" class="result-box">
          <div class="result-title">{{ $t('执行结果') }}</div>
          <pre>{{ resultText() }}</pre>
        </div>
        <div v-else class="result-empty">{{ $t('点击「执行模块」查看输出') }}</div>
      </template>
      <div class="drawer-footer">
        <el-button @click="dialogVisible = false">{{ $t('关闭') }}</el-button>
      </div>
    </el-drawer>
  </div>
</template>

<style scoped>
.page.embedded .page-header { justify-content: flex-end; flex-wrap: wrap; gap: var(--space-2); }
.module-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(250px, 1fr)); gap: var(--space-3); }
.module-card { padding: 18px; cursor: pointer; border: 1px solid transparent; background: var(--surface-1); transition: background .16s ease, border-color .16s ease; }
.module-card:hover { border-color: var(--brand); }
.module-head { display: flex; justify-content: space-between; align-items: center; }
.module-icon { color: var(--brand); }
.module-card h3 { margin: var(--space-3) 0 var(--space-1); font-size: var(--fs-md); font-weight: 600; }

.module-meta { margin-top: var(--space-2); font-size: var(--fs-xs); color: var(--text-faint); font-family: var(--font-mono); }
.risk-label { font-size: var(--fs-xs); color: var(--text-muted); }
.risk-low { color: var(--success); }
.risk-medium { color: var(--warning); }
.risk-high { color: var(--danger); }
.drawer-context { display: flex; align-items: center; justify-content: space-between; gap: var(--space-3); color: var(--text-muted); font-size: var(--fs-sm); }
.drawer-description { margin: var(--space-3) 0; color: var(--text-muted); font-size: var(--fs-sm); line-height: 1.6; }
.drawer-footer { display: flex; justify-content: flex-end; margin-top: var(--space-4); padding-top: var(--space-3); border-top: 1px solid var(--border-light); }
.param-form { margin-top: var(--space-3); }
.run-btn { margin: var(--space-3) 0; }
.result-box { margin-top: var(--space-2); }
.result-title { font-weight: 600; margin-bottom: var(--space-2); }
.result-box pre { margin: 0; padding: var(--space-3); background: var(--app-bg); border: 1px solid var(--border); border-radius: var(--radius-sm); max-height: 300px; overflow: auto; font-size: var(--fs-sm); line-height: 1.55; white-space: pre-wrap; word-break: break-all; }
.result-empty { padding: var(--space-4); text-align: center; color: var(--text-faint); font-size: var(--fs-sm); }
</style>
