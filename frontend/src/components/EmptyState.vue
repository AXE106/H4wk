<script setup lang="ts">
withDefaults(defineProps<{
  icon?: string
  title?: string
  description?: string
}>(), { icon: 'Files', title: '暂无数据' })
</script>

<template>
  <div class="empty-state">
    <el-icon :size="28" class="empty-icon"><component :is="icon" /></el-icon>
    <p class="empty-title">{{ $t(title) }}</p>
    <span v-if="description" class="empty-desc">{{ $t(description) }}</span>
    <slot />
  </div>
</template>

<style scoped>
.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--space-1);
  min-height: 120px;
  padding: var(--space-4) var(--space-3);
  color: var(--text-muted);
}
.empty-icon {
  color: var(--border);
}
.empty-title {
  margin: var(--space-1) 0 0;
  font-size: var(--fs-md);
  color: var(--text-regular);
}
.empty-desc {
  font-size: var(--fs-sm);
  color: var(--text-faint);
}
</style>
