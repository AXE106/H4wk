<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { pageHosts, createHostWithCredential } from '@/api/host'
import { createCredential, listCredentials } from '@/api/credential'
import { createSession } from '@/api/session'
import { useWorkbenchStore } from '@/stores/workbench'
import { useDashboardStore } from '@/stores/dashboard'
import { useUserStore } from '@/stores/user'
import type { CredentialView, HostView } from '@/types'
import { t } from '@/i18n'

const props = withDefaults(defineProps<{ defaultGroupId?: number | null }>(), { defaultGroupId: null })
const visible = defineModel<boolean>('visible', { default: false })
const emit = defineEmits<{ saved: [] }>()
const workbench = useWorkbenchStore()
const dashboard = useDashboardStore()
const userStore = useUserStore()
const saving = ref(false)
const authType = ref<'PASSWORD' | 'KEY'>('PASSWORD')
const form = reactive({ endpoint: '', secret: '', passphrase: '' })
const existingHost = ref<HostView | null>(null)
const credentials = ref<CredentialView[]>([])
const credentialChoice = ref<'new' | number>('new')
const parsedEndpoint = computed(() => parseEndpoint(form.endpoint))
const canUseExistingCredential = computed(() => Boolean(
  existingHost.value && typeof credentialChoice.value === 'number' &&
  userStore.can('host:view') && userStore.can('credential:view') && userStore.can('ssh:connect')
))
const permissionAllowed = computed(() => canUseExistingCredential.value || (
  userStore.can('ssh:connect') && userStore.can('credential:edit') &&
  (existingHost.value ? userStore.can('host:view') : userStore.can('host:edit'))
))
let lookupTimer: number | undefined
let lookupSequence = 0

function parseEndpoint(value: string): { username: string; hostname: string; port: number } | null {
  const input = value.trim()
  const match = input.match(/^([^@\s]+)@([a-zA-Z0-9._-]+)(?::(\d{1,5}))?$/)
  if (!match) return null
  const port = Number(match[3] || 22)
  if (!Number.isInteger(port) || port < 1 || port > 65535) return null
  return { username: match[1], hostname: match[2], port }
}

watch(() => form.endpoint, value => {
  if (lookupTimer) window.clearTimeout(lookupTimer)
  const sequence = ++lookupSequence
  existingHost.value = null
  credentials.value = []
  credentialChoice.value = 'new'
  const endpoint = parseEndpoint(value)
  if (!endpoint || !userStore.can('host:view')) return
  lookupTimer = window.setTimeout(async () => {
    try {
      const page = await pageHosts({ keyword: endpoint.hostname, page: 0, size: 100 })
      if (sequence !== lookupSequence) return
      const host = page.content.find(item =>
        item.hostname.toLowerCase() === endpoint.hostname.toLowerCase() && item.port === endpoint.port
      )
      if (!host) return
      existingHost.value = host
      credentials.value = await listCredentials(host.id)
      if (sequence !== lookupSequence) return
      const matching = credentials.value.find(item => item.username === endpoint.username)
      if (matching) credentialChoice.value = matching.id
    } catch {
      // A lookup failure should not prevent creating a new host entry.
    }
  }, 350)
})

async function connect(): Promise<void> {
  const endpoint = parsedEndpoint.value
  if (!endpoint) {
    ElMessage.warning(t('请输入 user@host 或 user@host:port'))
    return
  }
  if (!permissionAllowed.value) {
    ElMessage.warning(t('当前账号没有连接该主机或使用此凭据的权限'))
    return
  }
  const usingSavedCredential = canUseExistingCredential.value
  if (!usingSavedCredential && !form.secret.trim()) {
    ElMessage.warning(t('请输入密码或私钥，或选择一个已有凭据'))
    return
  }

  saving.value = true
  try {
    let host: HostView
    let credentialId: number
    if (existingHost.value) {
      host = existingHost.value
      if (usingSavedCredential && typeof credentialChoice.value === 'number') {
        credentialId = credentialChoice.value
      } else {
        const created = await createCredential(host.id, {
          name: `${endpoint.username}-quick`.slice(0, 64),
          username: endpoint.username,
          secret: form.secret,
          passphrase: form.passphrase || undefined,
          authType: authType.value
        })
        credentialId = created.id
      }
    } else {
      host = await createHostWithCredential({
        host: {
          // 非 22 端口时带上端口后缀，避免同一 IP 不同端口的主机撞名（后端按名称唯一校验）。
          name: endpoint.port === 22 ? endpoint.hostname : `${endpoint.hostname}:${endpoint.port}`,
          hostname: endpoint.hostname,
          port: endpoint.port,
          username: endpoint.username,
          authType: authType.value,
          osType: 'UNKNOWN',
          groupId: props.defaultGroupId
        },
        credential: {
          name: `${endpoint.username}-quick`.slice(0, 64),
          username: endpoint.username,
          secret: form.secret,
          passphrase: form.passphrase || undefined,
          authType: authType.value
        }
      })
      const savedCredentials = await listCredentials(host.id)
      const savedCredential = savedCredentials.find(item => item.username === endpoint.username) || savedCredentials[0]
      if (!savedCredential) throw new Error(t('主机已保存，但未找到刚创建的凭据'))
      credentialId = savedCredential.id
    }

    let session
    try {
      session = await createSession({ hostId: host.id, credentialId, columns: 120, rows: 32 })
    } catch {
      workbench.openHostWorkspace({ ...host, sessionUuid: null })
      workbench.refreshHostTree()
      dashboard.invalidate()
      ElMessage.warning(t('主机和凭据已保存，但 SSH 会话创建失败；可从会话管理中重试'))
      visible.value = false
      emit('saved')
      return
    }

    workbench.openHostWorkspace({ ...host, sessionUuid: session.uuid })
    workbench.openPage('terminal', { hostId: host.id, hostName: host.name, sessionUuid: session.uuid })
    workbench.refreshHostTree()
    dashboard.invalidate()
    form.secret = ''
    form.passphrase = ''
    visible.value = false
    emit('saved')
    ElMessage.success(t('SSH 会话已连接'))
  } catch {
    // Shared request interceptor reports API errors; preserve the draft for correction.
  } finally {
    saving.value = false
  }
}

function cancel(): void {
  form.endpoint = ''
  form.secret = ''
  form.passphrase = ''
  authType.value = 'PASSWORD'
  existingHost.value = null
  credentials.value = []
  credentialChoice.value = 'new'
  visible.value = false
}

onBeforeUnmount(() => {
  if (lookupTimer) window.clearTimeout(lookupTimer)
})
</script>

<template>
  <el-popover v-model:visible="visible" placement="bottom-end" :width="440" trigger="click" :teleported="true" popper-class="quick-connect-popper">
    <template #reference>
      <button type="button" class="quick-connect-reference">
        <el-icon :size="15"><Plus /></el-icon><span>{{ $t('快速连接') }}</span>
      </button>
    </template>
    <div class="quick-connect-content">
      <div class="quick-connect-title">{{ $t('连接主机') }}</div>
      <div class="quick-connect-row">
        <el-input v-model="form.endpoint" :placeholder="$t('user@host:port')" autofocus @keyup.enter="connect" />
        <el-tag v-if="existingHost" type="success" effect="plain">{{ $t('已存在') }}</el-tag>
      </div>
      <div v-if="credentials.length" class="quick-connect-row">
        <el-select v-model="credentialChoice" style="width: 100%" :placeholder="$t('选择已有凭据或新建')">
          <el-option :label="$t('新建凭据…')" value="new" />
          <el-option v-for="item in credentials" :key="item.id" :label="`${item.name} (${item.username})`" :value="item.id" />
        </el-select>
      </div>
      <div v-if="!canUseExistingCredential" class="quick-connect-row">
        <el-input
          v-model="form.secret"
          :type="authType === 'PASSWORD' ? 'password' : 'textarea'"
          :show-password="authType === 'PASSWORD'"
          :placeholder="authType === 'PASSWORD' ? $t('登录密码') : $t('粘贴私钥内容')"
          :autosize="authType === 'KEY' ? { minRows: 2, maxRows: 4 } : false"
          @keyup.enter="authType === 'PASSWORD' && connect()"
        />
        <el-select v-model="authType" style="width: 108px">
          <el-option :label="$t('密码')" value="PASSWORD" />
          <el-option :label="$t('私钥')" value="KEY" />
        </el-select>
      </div>
      <div v-if="!canUseExistingCredential && authType === 'KEY'" class="quick-connect-row">
        <el-input v-model="form.passphrase" type="password" show-password :placeholder="$t('私钥口令（可选）')" />
      </div>
      <div class="quick-connect-foot">
        <span>{{ existingHost ? $t('识别到已保存的主机') : $t('输入地址后会自动识别用户名、主机和端口') }}</span>
        <div class="quick-connect-actions">
          <el-button text @click="cancel">{{ $t('取消') }}</el-button>
          <el-button type="primary" :loading="saving" :disabled="!permissionAllowed" @click="connect">{{ $t('连接') }}</el-button>
        </div>
      </div>
    </div>
  </el-popover>
</template>

<style>
.quick-connect-popper { padding: 14px !important; border: 1px solid var(--border) !important; border-radius: 14px !important; background: var(--glass-surface) !important; -webkit-backdrop-filter: var(--glass-blur); backdrop-filter: var(--glass-blur); box-shadow: var(--shadow-pop) !important; }
.quick-connect-popper .el-popper__arrow::before { background: var(--surface-1) !important; border-color: var(--border) !important; }
.quick-connect-reference { height: 31px; display: inline-flex; align-items: center; gap: 6px; padding: 0 12px; border: 0; border-radius: 8px; background: var(--brand); color: var(--text-on-brand); font: inherit; font-size: 12px; font-weight: 600; cursor: pointer; white-space: nowrap; }
.quick-connect-reference:hover { filter: brightness(1.08); }
.quick-connect-content { display: flex; flex-direction: column; gap: 10px; }
.quick-connect-title { font-size: 14px; font-weight: 650; color: var(--text-primary); }
.quick-connect-row { display: flex; align-items: flex-start; gap: 8px; }
.quick-connect-row > .el-input { flex: 1; min-width: 0; }
.quick-connect-foot { display: flex; align-items: center; justify-content: space-between; gap: 8px; color: var(--text-faint); font-size: 11px; }
.quick-connect-actions { display: flex; align-items: center; gap: 4px; flex: none; }
@supports not ((backdrop-filter: blur(1px))) { .quick-connect-popper { background: var(--surface-1) !important; } }
@media (prefers-reduced-transparency: reduce) { .quick-connect-popper { background: var(--surface-1) !important; -webkit-backdrop-filter: none; backdrop-filter: none; } }
</style>
