<script setup lang="ts">
import { computed } from 'vue'
import { t } from '@/i18n'

const props = defineProps<{ status: string; label?: string }>()

const normalized = computed(() => (props.status || '').toUpperCase())

const tone = computed<'success' | 'warning' | 'danger' | 'info'>(() => {
  const value = normalized.value
  if (['ACTIVE', 'ONLINE', 'CONNECTED', 'SUCCESS', 'RUNNING', 'HEALTHY'].includes(value)) return 'success'
  if (['INACTIVE', 'IDLE', 'PAUSED', 'WARNING', 'UNKNOWN'].includes(value)) return 'warning'
  if (['TERMINATED', 'OFFLINE', 'FAILED', 'ERROR', 'NO_RESPONSE', 'CLOSED', 'DEAD'].includes(value)) return 'danger'
  return 'info'
})

const text = computed(() => props.label ? t(props.label) : (normalized.value.replace(/_/g, ' ') || t('未知')))
</script>

<template>
  <span class="status-tag" :class="`tone-${tone}`"><i class="dot" />{{ text }}</span>
</template>
