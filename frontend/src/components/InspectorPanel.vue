<script setup lang="ts">
import { computed, reactive, watch, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { updateHost } from '@/api/host'
import { listCredentials } from '@/api/credential'
import { useWorkbenchStore } from '@/stores/workbench'
import { useUserStore } from '@/stores/user'
import TaskDockPanel from '@/components/TaskDockPanel.vue'
import type { CredentialView, HostView } from '@/types'
import { t } from '@/i18n'

const props = withDefaults(defineProps<{ host?: HostView | null }>(), { host: null })
const emit = defineEmits<{ updated: [host: HostView] }>()
const workbench = useWorkbenchStore()
const userStore = useUserStore()
const target = computed(() => workbench.target)
const saving = ref(false)
const credentials = ref<CredentialView[]>([])
const credentialsLoading = ref(false)
let credentialRequest = 0
const edit = reactive({ name: '', hostname: '', port: 22, username: '', description: '', tags: '', groupId: null as number | null })
const canEdit = computed(() => Boolean(props.host && userStore.can('host:edit')))
const displayName = computed(() => props.host?.name || target.value?.hostName || target.value?.hostname || t('尚未选择主机'))
const displayAddress = computed(() => props.host?.hostname || target.value?.hostname || '—')
const displayStatus = computed(() => props.host?.status || target.value?.status || 'UNKNOWN')

function syncEdit(): void {
  const host = props.host
  if (!host) return
  Object.assign(edit, {
    name: host.name,
    hostname: host.hostname,
    port: host.port,
    username: host.username || '',
    description: host.description || '',
    tags: host.tags || '',
    groupId: host.groupId
  })
}
watch(() => props.host, syncEdit, { immediate: true })
watch(() => [props.host?.id, userStore.profile] as const, async ([hostId]) => {
  const requestId = ++credentialRequest
  credentials.value = []
  if (!hostId || !userStore.can('credential:view')) return
  credentialsLoading.value = true
  try {
    const result = await listCredentials(hostId)
    if (requestId === credentialRequest) credentials.value = result
  } catch {
    if (requestId === credentialRequest) credentials.value = []
  } finally {
    if (requestId === credentialRequest) credentialsLoading.value = false
  }
}, { immediate: true })

async function saveHost(): Promise<void> {
  if (!props.host || saving.value) return
  if (!edit.name.trim() || !edit.hostname.trim() || edit.port < 1 || edit.port > 65535) {
    ElMessage.warning(t('请检查主机名称、地址和端口'))
    return
  }
  saving.value = true
  try {
    const saved = await updateHost(props.host.id, {
      name: edit.name.trim(),
      hostname: edit.hostname.trim(),
      port: edit.port,
      username: edit.username.trim(),
      authType: props.host.authType,
      osType: props.host.osType || 'UNKNOWN',
      description: edit.description.trim(),
      tags: edit.tags.trim(),
      groupId: edit.groupId
    })
    syncEditFrom(saved)
    workbench.updateHostRecord(saved)
    emit('updated', saved)
    ElMessage.success(t('主机信息已保存'))
  } catch { /* shared request interceptor */ }
  finally { saving.value = false }
}

function syncEditFrom(host: HostView): void {
  Object.assign(edit, {
    name: host.name,
    hostname: host.hostname,
    port: host.port,
    username: host.username || '',
    description: host.description || '',
    tags: host.tags || '',
    groupId: host.groupId
  })
}

</script>

<template>
  <aside class="inspector-panel">
    <header class="inspector-header">
      <div><h2>{{ $t('检查器') }}</h2><span>{{ $t('当前上下文') }}</span></div>
    </header>

    <section class="inspector-section">
      <div class="inspector-section-title">{{ $t('主机') }}</div>
      <div class="inspector-host-name"><span class="inspector-status" :class="`status-${displayStatus}`" />{{ displayName }}</div>
      <div class="inspector-facts">
        <div><span>{{ $t('地址') }}</span><code>{{ displayAddress }}</code></div>
        <div><span>{{ $t('状态') }}</span><strong>{{ $t(displayStatus) }}</strong></div>
        <div><span>{{ $t('SSH 地址') }}</span><code>{{ props.host?.username || target?.hostName || '—' }}@{{ displayAddress }}:{{ props.host?.port || 22 }}</code></div>
        <div><span>{{ $t('系统') }}</span><strong>{{ props.host?.osType || '—' }}</strong></div>
        <div><span>{{ $t('会话') }}</span><code>{{ target?.sessionUuid ? target.sessionUuid.slice(0, 8) : '—' }}</code></div>
      </div>
      <div v-if="!target" class="inspector-empty">{{ $t('从侧边栏选择主机以查看详细信息') }}</div>
    </section>

    <section v-if="props.host && userStore.can('credential:view')" class="inspector-section">
      <div class="inspector-section-title">{{ $t('关联凭据') }}</div>
      <div v-if="credentialsLoading" class="inspector-credential-empty">{{ $t('正在加载…') }}</div>
      <div v-else-if="!credentials.length" class="inspector-credential-empty">{{ $t('暂无已保存凭据') }}</div>
      <div v-for="credential in credentials" :key="credential.id" class="inspector-credential-row">
        <span class="inspector-credential-icon"><el-icon><Key /></el-icon></span>
        <span class="inspector-credential-copy"><strong>{{ credential.name }}</strong><small>{{ credential.username }} · {{ credential.authType === 'KEY' ? $t('私钥') : $t('密码') }}</small></span>
        <el-tag v-if="credential.verified" size="small" type="success" effect="plain">{{ $t('已验证') }}</el-tag>
      </div>
    </section>

    <section v-if="canEdit" class="inspector-section inspector-advanced">
      <details>
        <summary>{{ $t('主机属性') }}</summary>
        <el-form label-position="top" class="inspector-form">
          <el-form-item :label="$t('主机名称')"><el-input v-model="edit.name" /></el-form-item>
          <div class="inspector-form-row">
            <el-form-item :label="$t('地址')"><el-input v-model="edit.hostname" /></el-form-item>
            <el-form-item :label="$t('端口')"><el-input-number v-model="edit.port" :min="1" :max="65535" controls-position="right" /></el-form-item>
          </div>
          <el-form-item :label="$t('SSH 用户名')"><el-input v-model="edit.username" /></el-form-item>
          <el-form-item :label="$t('标签')"><el-input v-model="edit.tags" :placeholder="$t('多个标签可用逗号分隔')" /></el-form-item>
          <el-form-item :label="$t('备注')"><el-input v-model="edit.description" type="textarea" :rows="2" /></el-form-item>
          <div class="inspector-form-actions"><el-button type="primary" :loading="saving" @click="saveHost">{{ $t('保存更改') }}</el-button></div>
        </el-form>
      </details>
    </section>

    <section v-if="userStore.can('task:view') || userStore.can('alert:view')" class="inspector-section inspector-task-section">
      <div class="inspector-section-title">{{ $t('后台任务与事件') }}</div>
      <div class="inspector-tasks"><TaskDockPanel /></div>
    </section>
  </aside>
</template>

<style scoped>
.inspector-panel { display: flex; flex: none; flex-direction: column; width: var(--inspector-w); min-width: 0; min-height: 0; overflow: hidden; border-left: 1px solid var(--border); background: var(--surface-sidebar); animation: hawk-drawer-right var(--motion-layout) var(--ease-enter) both; }
.inspector-header { display: flex; flex: none; align-items: center; justify-content: space-between; height: 58px; padding: 0 var(--space-4); border-bottom: var(--divider); }
.inspector-header h2 { margin: 0 0 2px; color: var(--text-primary); font-size: var(--font-size-md); font-weight: 650; }
.inspector-header span { color: var(--text-faint); font-size: var(--font-size-xs); }
.inspector-section { padding: var(--space-4); border-bottom: var(--divider); }
.inspector-section-title { margin-bottom: var(--space-3); color: var(--text-muted); font-size: var(--font-size-xs); font-weight: 650; }
.inspector-host-name { display: flex; align-items: center; gap: var(--space-2); color: var(--text-primary); font-size: var(--font-size-md); font-weight: 620; }
.inspector-status { width: 8px; height: 8px; flex: none; border-radius: var(--radius-pill); background: var(--text-faint); }
.inspector-status.status-ONLINE { background: var(--success); }
.inspector-status.status-OFFLINE, .inspector-status.status-DEAD { background: var(--danger); }
.inspector-facts { display: flex; flex-direction: column; gap: 10px; margin-top: var(--space-3); }
.inspector-facts > div { display: flex; justify-content: space-between; gap: var(--space-3); min-width: 0; font-size: var(--font-size-xs); }
.inspector-facts span { color: var(--text-faint); }
.inspector-facts code, .inspector-facts strong { overflow: hidden; color: var(--text-regular); font: var(--font-size-xs) var(--font-mono); text-overflow: ellipsis; white-space: nowrap; }
.inspector-empty { padding-top: 10px; color: var(--text-faint); font-size: var(--font-size-xs); }
.inspector-credential-empty { color: var(--text-faint); font-size: var(--font-size-xs); }
.inspector-credential-row { display: flex; align-items: center; gap: 10px; min-width: 0; padding: 8px 0; }
.inspector-credential-icon { display: grid; place-items: center; width: 30px; height: 30px; flex: none; border: 1px solid var(--border-light); border-radius: var(--radius-sm); background: var(--surface-2); color: var(--text-muted); transition: border-color var(--motion-fast) var(--ease-standard), background var(--motion-fast) var(--ease-standard), color var(--motion-fast) var(--ease-standard); }
.inspector-credential-copy { display: flex; flex: 1; flex-direction: column; min-width: 0; gap: 3px; }
.inspector-credential-copy strong { overflow: hidden; color: var(--text-primary); font-size: var(--font-size-xs); font-weight: 620; text-overflow: ellipsis; white-space: nowrap; }
.inspector-credential-copy small { overflow: hidden; color: var(--text-faint); font-size: var(--font-size-2xs); text-overflow: ellipsis; white-space: nowrap; }
.inspector-advanced details { color: var(--text-muted); font-size: var(--font-size-sm); }
.inspector-advanced summary { cursor: pointer; user-select: none; }
.inspector-form { padding-top: var(--space-3); }
.inspector-form :deep(.el-form-item) { margin-bottom: var(--space-3); }
.inspector-form :deep(.el-form-item__label) { padding-bottom: 4px; line-height: 1.3; }
.inspector-form-row { display: grid; grid-template-columns: minmax(0, 1fr) 100px; gap: var(--space-2); }
.inspector-form-actions { display: flex; justify-content: flex-end; }
.inspector-task-section { display: flex; flex: 1; flex-direction: column; min-height: 0; overflow: hidden; }
.inspector-task-section .inspector-section-title { flex: none; }
.inspector-tasks { flex: 1; min-height: 0; overflow: hidden; margin-top: -3px; }
@media (max-width: 1050px) { .inspector-panel { position: absolute; z-index: var(--z-sidebar); top: 0; right: 0; bottom: 0; box-shadow: var(--shadow-3); } }
@media (max-width: 620px) { .inspector-panel { width: min(92vw, var(--inspector-w)); } }
</style>
