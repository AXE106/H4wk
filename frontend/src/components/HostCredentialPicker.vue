<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { pageHosts } from '@/api/host'
import { listCredentials } from '@/api/credential'
import type { HostView, CredentialView } from '@/types'

const props = defineProps<{
  hostId: number | null
  credentialId: number | null
  hostPlaceholder?: string
  credentialPlaceholder?: string
}>()

const emit = defineEmits<{
  'update:hostId': [value: number | null]
  'update:credentialId': [value: number | null]
  change: [hostId: number | null, credentialId: number | null]
}>()

const hosts = ref<HostView[]>([])
const credentials = ref<CredentialView[]>([])
const loadingHosts = ref(false)
const loadingCredentials = ref(false)

async function loadHosts(): Promise<void> {
  loadingHosts.value = true
  try {
    const page = await pageHosts({ page: 0, size: 200 })
    hosts.value = page.content
  } catch {
    hosts.value = []
  } finally {
    loadingHosts.value = false
  }
}

async function loadCredentials(hostId: number | null): Promise<void> {
  credentials.value = []
  if (!hostId) return
  loadingCredentials.value = true
  try {
    credentials.value = await listCredentials(hostId)
  } catch {
    credentials.value = []
  } finally {
    loadingCredentials.value = false
  }
}

function onHostChange(value: number | null): void {
  emit('update:hostId', value)
  emit('update:credentialId', null)
  emit('change', value, null)
}

function onCredentialChange(value: number | null): void {
  emit('update:credentialId', value)
  emit('change', props.hostId, value)
}

watch(() => props.hostId, (value) => {
  void loadCredentials(value)
}, { immediate: true })

onMounted(() => {
  void loadHosts()
})

function refresh(): Promise<void> {
  return loadHosts()
}

defineExpose({ refresh, hosts, credentials })
</script>

<template>
  <div class="host-credential-picker">
    <el-select
      :model-value="hostId"
      :placeholder="hostPlaceholder || $t('请选择主机')"
      :loading="loadingHosts"
      clearable
      filterable
      @update:model-value="onHostChange"
    >
      <el-option v-for="host in hosts" :key="host.id" :label="host.name" :value="host.id">
        <span>{{ host.name }}</span>
        <span class="option-hint">{{ host.hostname }}:{{ host.port }}</span>
      </el-option>
    </el-select>
    <el-select
      :model-value="credentialId"
      :placeholder="credentialPlaceholder || $t('默认凭据')"
      :loading="loadingCredentials"
      :disabled="!hostId"
      clearable
      filterable
      @update:model-value="onCredentialChange"
    >
      <el-option
        v-for="cred in credentials"
        :key="cred.id"
        :label="`${cred.name} (${cred.username})`"
        :value="cred.id"
      />
    </el-select>
  </div>
</template>

<style scoped>
.host-credential-picker {
  display: flex;
  align-items: center;
  gap: var(--space-2);
}
.host-credential-picker :deep(.el-select) {
  width: 180px;
}
.option-hint {
  float: right;
  color: var(--text-faint);
  font-size: var(--fs-xs);
}
@media (max-width: 900px) {
  .host-credential-picker { flex-wrap: wrap; }
}
</style>
