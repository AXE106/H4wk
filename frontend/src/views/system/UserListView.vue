<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { createUser, deleteUser, listRoles, pageUsers, updateUser } from '@/api/user'
import type { RoleView, UserView } from '@/types'
import { useUserStore } from '@/stores/user'
import { t } from '@/i18n'

interface UserForm {
  username: string
  password: string
  nickname: string
  email: string
  enabled: boolean
  roleCodes: string[]
}

const loading = ref(false)
const userStore = useUserStore()
const canManageUsers = computed(() => userStore.can('system:user:edit'))
const canAssignRoles = computed(() => userStore.can('system:role:edit'))
const isAdmin = computed(() => userStore.profile?.roles.includes('ADMIN') ?? false)
const rows = ref<UserView[]>([])
const roles = ref<RoleView[]>([])
const total = ref(0)
const pageNo = ref(1)
const pageSize = ref(10)
const keyword = ref('')
const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const formRef = ref<FormInstance>()

const defaultForm: UserForm = {
  username: '',
  password: '',
  nickname: '',
  email: '',
  enabled: true,
  roleCodes: []
}
const form = reactive<UserForm>({ ...defaultForm })

const rules = computed<FormRules>(() => ({
  username: [{ required: editingId.value === null, message: t('请输入用户名'), trigger: 'blur' }],
  password: [{ required: editingId.value === null, message: t('请输入密码'), trigger: 'blur' }]
}))

// 角色展示统一按 code 映射成中文 key，再由 t 按当前语言翻译
const ROLE_SOURCE: Record<string, string> = {
  ADMIN: '系统管理员',
  OPS: '运维工程师'
}
function roleLabel(code: string): string {
  return t(ROLE_SOURCE[code] || code)
}
function roleOptionLabel(role: RoleView): string {
  const key = ROLE_SOURCE[role.code]
  return key ? t(key) : role.name
}

async function loadData(): Promise<void> {
  loading.value = true
  try {
    const result = await pageUsers({
      keyword: keyword.value || undefined,
      page: pageNo.value - 1,
      size: pageSize.value
    })
    rows.value = result.content
    total.value = result.total
  } catch {
    // 忽略
  } finally {
    loading.value = false
  }
}

function openCreate(): void {
  editingId.value = null
  Object.assign(form, defaultForm, { roleCodes: [] })
  dialogVisible.value = true
}

function openEdit(row: UserView): void {
  editingId.value = row.id
  Object.assign(form, {
    username: row.username,
    password: '',
    nickname: row.nickname || '',
    email: row.email || '',
    enabled: row.enabled,
    roleCodes: [...row.roles]
  })
  dialogVisible.value = true
}

async function submit(): Promise<void> {
  if (!formRef.value) return
  await formRef.value.validate(async (valid) => {
    if (!valid) return
    try {
      const payload = {
        username: form.username,
        password: form.password,
        nickname: form.nickname,
        email: form.email,
        enabled: form.enabled,
        ...(canAssignRoles.value ? { roleCodes: form.roleCodes } : {})
      }
      if (editingId.value === null) {
        await createUser(payload)
        ElMessage.success(t('用户创建成功'))
      } else {
        await updateUser(editingId.value, payload)
        ElMessage.success(t('用户更新成功'))
      }
      dialogVisible.value = false
      await loadData()
    } catch {
      // 忽略
    }
  })
}

async function remove(row: UserView): Promise<void> {
  try {
    await ElMessageBox.confirm(
      t('确定删除用户“{name}”吗？', { name: row.username }),
      t('警告'),
      { type: 'warning' }
    )
    await deleteUser(row.id)
    ElMessage.success(t('用户已删除'))
    await loadData()
  } catch {
    // 用户已取消
  }
}

watch([pageNo, pageSize], () => loadData())
onMounted(async () => {
  await loadData()
  if (canAssignRoles.value) {
    try {
      roles.value = await listRoles()
    } catch {
      // 忽略
    }
  }
})
</script>

<template>
  <div class="page-container">
    <div class="page-header">
      <div>
        <h2 class="page-title">{{ $t('用户管理') }}</h2>
      </div>
      <el-button v-if="canManageUsers" type="primary" @click="openCreate">
        <el-icon><Plus /></el-icon>{{ $t('新建用户') }}
      </el-button>
    </div>

    <div class="panel table-panel">
      <div class="toolbar">
        <el-input v-model="keyword" :placeholder="$t('搜索用户名或昵称')" clearable style="width: 260px" @keyup.enter="pageNo = 1; loadData()" />
        <el-button @click="pageNo = 1; loadData()">
          <el-icon><Search /></el-icon>{{ $t('搜索') }}
        </el-button>
      </div>

      <el-table v-loading="loading" :data="rows" style="width: 100%">
        <el-table-column prop="username" :label="$t('用户名')" min-width="140" />
        <el-table-column prop="nickname" :label="$t('昵称')" min-width="140" />
        <el-table-column prop="email" :label="$t('邮箱')" min-width="180" />
        <el-table-column :label="$t('角色')" min-width="150">
          <template #default="{ row }">
            <span v-for="role in row.roles" :key="role" class="role-label">{{ roleLabel(role) }}</span>
          </template>
        </el-table-column>
        <el-table-column :label="$t('状态')" width="100">
          <template #default="{ row }">
            <span class="user-state" :class="row.enabled ? 'is-enabled' : 'is-disabled'">
              {{ row.enabled ? $t('已启用') : $t('已禁用') }}
            </span>
          </template>
        </el-table-column>
        <el-table-column :label="$t('创建时间')" width="170">
          <template #default="{ row }">{{ row.createdAt?.replace('T', ' ').slice(0, 19) }}</template>
        </el-table-column>
        <el-table-column v-if="canManageUsers || isAdmin" :label="$t('操作')" width="150" fixed="right">
          <template #default="{ row }">
            <el-button v-if="canManageUsers" link type="primary" @click="openEdit(row)">{{ $t('编辑') }}</el-button>
            <el-button v-if="isAdmin" link type="danger" @click="remove(row)">{{ $t('删除') }}</el-button>
          </template>
        </el-table-column>
        <template #empty><div class="empty">{{ $t('暂无用户') }}</div></template>
      </el-table>

      <div class="pagination">
        <el-pagination
          v-model:current-page="pageNo"
          v-model:page-size="pageSize"
          :page-sizes="[10, 20, 50]"
          :total="total"
          layout="total, sizes, prev, pager, next"
        />
      </div>
    </div>

    <el-dialog v-model="dialogVisible" :title="editingId === null ? $t('新建用户') : $t('编辑用户')" width="520px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item :label="$t('用户名')" prop="username">
          <el-input v-model="form.username" :disabled="editingId !== null" :placeholder="$t('登录账号')" />
        </el-form-item>
        <el-form-item :label="editingId === null ? $t('密码') : $t('新密码')" prop="password">
          <el-input v-model="form.password" type="password" show-password
                    :placeholder="editingId === null ? $t('至少 8 位') : $t('留空则不修改')" />
        </el-form-item>
        <el-form-item :label="$t('昵称')">
          <el-input v-model="form.nickname" />
        </el-form-item>
        <el-form-item :label="$t('邮箱')">
          <el-input v-model="form.email" />
        </el-form-item>
        <el-form-item v-if="canAssignRoles" :label="$t('角色')">
          <el-select v-model="form.roleCodes" multiple :placeholder="$t('请选择角色')" style="width: 100%">
            <el-option v-for="role in roles" :key="role.code" :label="roleOptionLabel(role)" :value="role.code" />
          </el-select>
        </el-form-item>
        <el-form-item :label="$t('状态')">
          <el-switch v-model="form.enabled" :active-text="$t('启用')" :inactive-text="$t('禁用')" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">{{ $t('取消') }}</el-button>
        <el-button type="primary" @click="submit">{{ $t('保存') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.toolbar {
  gap: var(--space-2);
  margin-bottom: var(--space-3);
}

.role-label {
  display: inline-block;
  margin-right: 8px;
  color: var(--text-regular);
  font-size: var(--fs-sm);
}
.user-state { font-size: var(--fs-sm); }
.user-state.is-enabled { color: var(--success); }
.user-state.is-disabled { color: var(--text-faint); }
</style>
