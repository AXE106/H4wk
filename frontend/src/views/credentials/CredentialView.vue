<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { pageHosts } from '@/api/host'
import {
  createCredential,
  deleteCredential,
  listCredentials,
  testCredential,
  updateCredential
} from '@/api/credential'
import type { CredentialView, HostView } from '@/types'
import { useUserStore } from '@/stores/user'
import { t, localizeMessage } from '@/i18n'

const userStore = useUserStore()
const canEdit = computed(() => userStore.can('credential:edit'))
const canTest = computed(() => userStore.can('ssh:connect'))
const hosts = ref<HostView[]>([])
const selectedHost = ref<number | null>(null)
const rows = ref<CredentialView[]>([])
const loading = ref(false)
const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const formRef = ref<FormInstance>()
const testingId = ref<number | null>(null)

// 凭据始终绑定页面顶部选中的主机；在弹窗中显式展示该主机，
// 让“测试”按钮的目标（用此凭据 SSH 登录所属主机）清晰可见。
const selectedHostDisplay = computed(() => {
  const host = hosts.value.find(item => item.id === selectedHost.value)
  if (!host) return ''
  const address = host.port === 22 ? host.hostname : `${host.hostname}:${host.port}`
  // 名称即地址（或名称已含地址）时只展示地址，避免“地址 (地址)”式冗余。
  return host.name === host.hostname || host.name === address ? address : `${host.name} (${address})`
})

const form = reactive({
  name: '',
  username: 'root',
  authType: 'PASSWORD' as 'PASSWORD' | 'KEY',
  secret: '',
  passphrase: ''
})

const rules = computed<FormRules>(() => ({
  name: [{ required: true, message: t('请输入凭据名称'), trigger: 'blur' }],
  username: [{ required: true, message: t('请输入 SSH 用户名'), trigger: 'blur' }],
  secret: [{ required: true, message: t('请输入密码或私钥'), trigger: 'blur' }]
}))

async function loadHosts(): Promise<void> {
  try {
    const page = await pageHosts({ page: 0, size: 200 })
    hosts.value = page.content
    if (!selectedHost.value && page.content.length) {
      selectedHost.value = page.content[0].id
    }
    await loadCredentials()
  } catch {
    // 由拦截器统一处理
  }
}

function onHostChange(): void {
  // 清除上一个主机的测试状态，避免反馈被误认为属于当前主机。
  void loadCredentials()
}

async function loadCredentials(): Promise<void> {
  if (!selectedHost.value) {
    rows.value = []
    return
  }
  loading.value = true
  try {
    rows.value = await listCredentials(selectedHost.value)
  } catch {
    rows.value = []
  } finally {
    loading.value = false
  }
}

function openCreate(): void {
  editingId.value = null
  form.name = ''
  form.username = 'root'
  form.authType = 'PASSWORD'
  form.secret = ''
  form.passphrase = ''
  dialogVisible.value = true
}

function openEdit(row: CredentialView): void {
  editingId.value = row.id
  form.name = row.name
  form.username = row.username
  form.authType = row.authType
  form.secret = ''
  form.passphrase = ''
  dialogVisible.value = true
}

async function submit(): Promise<void> {
  if (!formRef.value || !selectedHost.value) return
  try {
    await formRef.value.validate()
  } catch {
    return
  }
  try {
    if (editingId.value === null) {
      await createCredential(selectedHost.value, {
        name: form.name,
        username: form.username,
        authType: form.authType,
        secret: form.secret,
        passphrase: form.passphrase || undefined
      })
      ElMessage.success(t('凭据创建成功'))
    } else {
      await updateCredential(selectedHost.value, editingId.value, {
        name: form.name,
        username: form.username,
        authType: form.authType,
        secret: form.secret,
        passphrase: form.passphrase || undefined
      })
      ElMessage.success(t('凭据更新成功'))
    }
    dialogVisible.value = false
    await loadCredentials()
  } catch {
    // 由拦截器统一处理
  }
}

async function remove(row: CredentialView): Promise<void> {
  if (!selectedHost.value) return
  try {
    await ElMessageBox.confirm(
      t('确定删除凭据“{name}”吗？', { name: row.name }),
      t('确认'),
      { type: 'warning' }
    )
    await deleteCredential(selectedHost.value, row.id)
    ElMessage.success(t('凭据已删除'))
    await loadCredentials()
  } catch {
    // 已取消或由拦截器处理
  }
}

async function test(row: CredentialView): Promise<void> {
  if (!selectedHost.value) return
  testingId.value = row.id
  try {
    const result = await testCredential(selectedHost.value, row.id)
    if (result.success) {
      ElMessage.success(t('连接成功（{ms} 毫秒）', { ms: result.elapsedMs }))
      await loadCredentials()
    } else {
      ElMessage.error(localizeMessage(result.detail) || t('连接失败'))
    }
  } catch {
    // 由拦截器统一处理
  } finally {
    testingId.value = null
  }
}

onMounted(() => void loadHosts())
</script>

<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h2 class="page-title">{{ $t('SSH 凭据') }}</h2>
      </div>
      <div class="header-actions">
        <el-select v-model="selectedHost" :placeholder="$t('请选择主机')" style="width: 220px" @change="onHostChange">
          <el-option v-for="host in hosts" :key="host.id" :label="host.name" :value="host.id" />
        </el-select>
        <el-button v-if="canEdit" type="primary" :disabled="!selectedHost" @click="openCreate">
          <el-icon><Plus /></el-icon>{{ $t('新建凭据') }}
        </el-button>
      </div>
    </div>

    <el-card class="panel" shadow="never">
      <el-table :data="rows" v-loading="loading" style="width: 100%">
        <el-table-column prop="name" :label="$t('名称')" min-width="160" />
        <el-table-column prop="username" :label="$t('SSH 用户')" width="140" />
        <el-table-column prop="authType" :label="$t('认证方式')" width="120" />
        <el-table-column :label="$t('主机密钥')" width="110">
          <template #default="{ row }">
            <el-tag :type="row.verified ? 'success' : 'info'" size="small">
              {{ row.verified ? $t('已验证') : $t('未验证') }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column v-if="canEdit || canTest" :label="$t('操作')" width="220" fixed="right">
          <template #default="{ row }">
            <el-button v-if="canTest" link type="primary" :loading="testingId === row.id" @click="test(row)">{{ $t('测试') }}</el-button>
            <el-button v-if="canEdit" link type="primary" @click="openEdit(row)">{{ $t('编辑') }}</el-button>
            <el-button v-if="canEdit" link type="danger" @click="remove(row)">{{ $t('删除') }}</el-button>
          </template>
        </el-table-column>
        <template #empty><div class="empty">{{ $t('该主机暂无凭据') }}</div></template>
      </el-table>
    </el-card>

    <el-dialog v-model="dialogVisible" :title="editingId === null ? $t('新建凭据') : $t('编辑凭据')" width="520px">
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <el-form-item :label="$t('所属主机')">
          <el-input :model-value="selectedHostDisplay" disabled />
        </el-form-item>
        <el-form-item :label="$t('凭据名称')" prop="name">
          <el-input v-model="form.name" :placeholder="$t('例如：root-密码')" />
        </el-form-item>
        <el-form-item :label="$t('SSH 用户名')" prop="username">
          <el-input v-model="form.username" placeholder="e.g. root" />
        </el-form-item>
        <el-form-item :label="$t('认证方式')">
          <el-select v-model="form.authType" style="width: 100%">
            <el-option :label="$t('密码')" value="PASSWORD" />
            <el-option :label="$t('私钥')" value="KEY" />
          </el-select>
        </el-form-item>
        <el-form-item :label="form.authType === 'KEY' ? $t('私钥（PEM）') : $t('密码')" prop="secret">
          <el-input v-model="form.secret" type="textarea" :rows="4" :placeholder="editingId === null ? $t('必填') : $t('留空则保持原值')" />
        </el-form-item>
        <el-form-item v-if="form.authType === 'KEY'" :label="$t('私钥口令')">
          <el-input v-model="form.passphrase" type="password" show-password :placeholder="$t('可选')" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">{{ $t('取消') }}</el-button>
        <el-button type="primary" @click="submit">{{ $t('保存') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

