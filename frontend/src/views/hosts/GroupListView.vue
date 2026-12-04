<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { createGroup, deleteGroup, listGroups, updateGroup } from '@/api/host'
import { useWorkbenchStore } from '@/stores/workbench'
import { useUserStore } from '@/stores/user'
import type { GroupView } from '@/types'
import { t } from '@/i18n'

const workbench = useWorkbenchStore()
const userStore = useUserStore()

const loading = ref(false)
const rows = ref<GroupView[]>([])
const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const formRef = ref<FormInstance>()

const defaultForm = { name: '', description: '', color: '#6b9bd1' }
const form = reactive({ ...defaultForm })

const rules = computed<FormRules>(() => ({
  name: [{ required: true, message: t('请输入分组名称'), trigger: 'blur' }]
}))

async function loadData(): Promise<void> {
  loading.value = true
  try {
    rows.value = await listGroups()
  } catch {
    // 忽略
  } finally {
    loading.value = false
  }
}

function openCreate(): void {
  editingId.value = null
  Object.assign(form, defaultForm)
  dialogVisible.value = true
}

function openEdit(row: GroupView): void {
  editingId.value = row.id
  Object.assign(form, {
    name: row.name,
    description: row.description || '',
    color: row.color
  })
  dialogVisible.value = true
}

async function submit(): Promise<void> {
  if (!formRef.value) return
  await formRef.value.validate(async (valid) => {
    if (!valid) return
    try {
      if (editingId.value === null) {
        await createGroup(form)
        ElMessage.success(t('分组创建成功'))
      } else {
        await updateGroup(editingId.value, form)
        ElMessage.success(t('分组更新成功'))
      }
      dialogVisible.value = false
      await loadData()
      workbench.refreshHostTree()
    } catch {
      // 忽略
    }
  })
}

async function remove(row: GroupView): Promise<void> {
  try {
    await ElMessageBox.confirm(
      t('确定删除分组“{name}”吗？组内主机将变为未分组。', { name: row.name }),
      t('警告'),
      { type: 'warning' }
    )
    await deleteGroup(row.id)
    ElMessage.success(t('分组已删除'))
    await loadData()
    workbench.refreshHostTree()
  } catch {
    // 用户已取消
  }
}

onMounted(loadData)
</script>

<template>
  <div class="page-container">
    <div class="page-header">
      <div>
        <h2 class="page-title">{{ $t('主机分组') }}</h2>
      </div>
      <el-button v-if="userStore.can('host:edit')" type="primary" @click="openCreate">
        <el-icon><Plus /></el-icon>{{ $t('新建分组') }}
      </el-button>
    </div>

    <div class="panel table-panel">
      <el-table v-loading="loading" :data="rows" style="width: 100%">
        <el-table-column prop="name" :label="$t('分组名称')" min-width="180" />
        <el-table-column :label="$t('颜色')" width="120">
          <template #default="{ row }">
            <span class="color-dot" :style="{ backgroundColor: row.color }" :title="row.color" />
          </template>
        </el-table-column>
        <el-table-column prop="hostCount" :label="$t('主机数量')" width="120" />
        <el-table-column prop="description" :label="$t('描述')" min-width="220" />
        <el-table-column v-if="userStore.can('host:edit') || userStore.can('host:delete')" :label="$t('操作')" width="150" fixed="right">
          <template #default="{ row }">
            <el-button v-if="userStore.can('host:edit')" link type="primary" @click="openEdit(row)">{{ $t('编辑') }}</el-button>
            <el-button v-if="userStore.can('host:delete')" link type="danger" @click="remove(row)">{{ $t('删除') }}</el-button>
          </template>
        </el-table-column>
        <template #empty><div class="empty">{{ $t('暂无分组，点击“新建分组”开始创建。') }}</div></template>
      </el-table>
    </div>

    <el-dialog v-model="dialogVisible" :title="editingId === null ? $t('新建分组') : $t('编辑分组')" width="460px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item :label="$t('分组名称')" prop="name">
          <el-input v-model="form.name" :placeholder="$t('例如：生产环境')" />
        </el-form-item>
        <el-form-item :label="$t('颜色')">
          <el-color-picker v-model="form.color" />
        </el-form-item>
        <el-form-item :label="$t('描述')">
          <el-input v-model="form.description" type="textarea" :rows="3" />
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
.color-dot {
  display: inline-block;
  width: 10px;
  height: 10px;
  border-radius: 50%;
  margin-right: var(--space-2);
  vertical-align: middle;
}

</style>
