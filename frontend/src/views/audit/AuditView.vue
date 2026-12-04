<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { pageAuditLogs } from '@/api/audit'
import type { AuditLogView } from '@/types'

const loading = ref(false)
const rows = ref<AuditLogView[]>([])
const total = ref(0)
const pageNo = ref(1)
const pageSize = ref(10)
const username = ref('')
const operation = ref('')

async function loadData(): Promise<void> {
  loading.value = true
  try {
    const result = await pageAuditLogs({
      username: username.value || undefined,
      operation: operation.value || undefined,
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

watch([pageNo, pageSize], () => loadData())
onMounted(loadData)
</script>

<template>
  <div class="page-container">
    <div class="page-header">
      <div>
        <h2 class="page-title">{{ $t('审计日志') }}</h2>
      </div>
    </div>

    <div class="panel table-panel">
      <div class="toolbar">
        <el-input v-model="username" :placeholder="$t('用户名')" clearable style="width: 180px" />
        <el-input v-model="operation" :placeholder="$t('操作，例如：HOST_CREATE')" clearable style="width: 230px" />
        <el-button @click="pageNo = 1; loadData()">
          <el-icon><Search /></el-icon>{{ $t('搜索') }}
        </el-button>
      </div>

      <el-table v-loading="loading" :data="rows" style="width: 100%">
        <el-table-column type="expand">
          <template #default="{ row }">
            <div class="detail">
              <div><span class="detail-label">{{ $t('资源') }}</span><span>{{ row.resource || '-' }}</span></div>
              <div class="detail-content"><span class="detail-label">{{ $t('详情') }}</span><span>{{ $localizeMessage(row.detail) || '-' }}</span></div>
            </div>
          </template>
        </el-table-column>
        <el-table-column :label="$t('时间')" width="180">
          <template #default="{ row }">{{ row.createdAt?.replace('T', ' ').slice(0, 19) }}</template>
        </el-table-column>
        <el-table-column prop="username" :label="$t('用户')" width="130" />
        <el-table-column prop="operation" :label="$t('操作')" width="180" />
        <el-table-column prop="resource" :label="$t('资源')" width="150" />
        <el-table-column :label="$t('来源 IP')" width="150">
          <template #default="{ row }">{{ row.clientIp || '-' }}</template>
        </el-table-column>
        <template #empty><div class="empty">{{ $t('暂无审计记录') }}</div></template>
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
  </div>
</template>

<style scoped>
:deep(.el-table__cell) { padding-top: 11px; padding-bottom: 11px; }
.toolbar {
  gap: var(--space-2);
  margin-bottom: var(--space-3);
}

.detail {
  display: grid;
  gap: 8px;
  margin: 4px 12px;
  padding: 12px 14px;
  border-radius: var(--radius-md);
  background: var(--surface-2);
  color: var(--text-muted);
  font-size: var(--fs-sm);
  white-space: pre-wrap;
  word-break: break-all;
}

.detail-label { display: inline-block; min-width: 48px; margin-right: 8px; color: var(--text-faint); }
.detail-content { white-space: pre-wrap; word-break: break-word; }
</style>
