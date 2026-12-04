<script setup lang="ts">
withDefaults(defineProps<{
  label: string
  value: string | number
  icon?: string
  tone?: 'brand' | 'success' | 'warning' | 'danger' | 'purple' | 'cyan'
  hint?: string
  clickable?: boolean
}>(), { icon: 'DataBoard', tone: 'brand' })
</script>

<template>
  <div class="panel stat-card" :class="{ clickable }">
    <div class="stat-icon" :class="`tone-${tone}`">
      <el-icon :size="16"><component :is="icon" /></el-icon>
    </div>
    <div class="stat-body">
      <div class="stat-label">{{ label }}</div>
      <div class="stat-value">{{ value }}</div>
      <div v-if="hint" class="stat-hint">{{ hint }}</div>
    </div>
    <slot name="extra" />
  </div>
</template>

<style scoped>
.stat-card {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  min-height: 72px;
  padding: var(--space-3);
}
.stat-card.clickable {
  cursor: pointer;
}
.stat-card.clickable:hover {
  border-color: var(--brand);
  background: var(--surface-2);
}
.stat-icon {
  width: 32px;
  height: 32px;
  border-radius: var(--radius-sm);
  display: flex;
  align-items: center;
  justify-content: center;
  flex: none;
}
.tone-brand { color: var(--brand); background: var(--brand-soft); }
.tone-success { color: var(--success); background: var(--success-soft); }
.tone-warning { color: var(--warning); background: var(--warning-soft); }
.tone-danger { color: var(--danger); background: var(--danger-soft); }
.tone-purple { color: var(--purple); background: var(--purple-soft); }
.tone-cyan { color: var(--cyan); background: var(--cyan-soft); }
.stat-body {
  min-width: 0;
}
.stat-label {
  font-size: var(--fs-sm);
  color: var(--text-muted);
  margin-bottom: var(--space-1);
}
.stat-hint {
  font-size: var(--fs-xs);
  color: var(--text-faint);
  margin-top: var(--space-1);
}
</style>
