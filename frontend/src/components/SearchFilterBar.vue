<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'

const props = withDefaults(defineProps<{
  modelValue: string
  placeholder?: string
  shortcut?: boolean
  immediate?: boolean
}>(), {
  placeholder: '搜索或过滤数据',
  shortcut: true,
  immediate: true
})

const emit = defineEmits<{
  'update:modelValue': [value: string]
  search: [value: string]
}>()

const local = ref(props.modelValue)
const inputRef = ref<{ focus: () => void } | null>(null)

watch(() => props.modelValue, (value) => {
  if (value !== local.value) local.value = value
})

function onInput(): void {
  emit('update:modelValue', local.value)
  if (props.immediate) emit('search', local.value)
}

function onEnter(): void {
  emit('update:modelValue', local.value)
  emit('search', local.value)
}

function clear(): void {
  local.value = ''
  onInput()
}

function onKeydown(event: KeyboardEvent): void {
  if (!props.shortcut) return
  if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'f') {
    // 已聚焦输入框时不拦截浏览器默认行为；同页多个搜索栏也只有第一个获得焦点
    const active = document.activeElement as HTMLElement | null
    if (active && ['INPUT', 'TEXTAREA'].includes(active.tagName)) return
    event.preventDefault()
    inputRef.value?.focus()
  }
}

onMounted(() => window.addEventListener('keydown', onKeydown))
onBeforeUnmount(() => window.removeEventListener('keydown', onKeydown))
</script>

<template>
  <div class="search-filter-bar">
    <el-input
      ref="inputRef"
      v-model="local"
      :placeholder="$t(placeholder)"
      clearable
      size="default"
      class="search-input"
      @input="onInput"
      @keyup.enter="onEnter"
      @clear="clear"
    >
      <template #prefix><el-icon><Search /></el-icon></template>
    </el-input>
    <span v-if="shortcut" class="shortcut-hint">Ctrl + F</span>
    <slot />
  </div>
</template>

<style scoped>
.search-filter-bar {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  min-width: 220px;
}
.search-input {
  width: 220px;
}
.shortcut-hint {
  flex: none;
  padding: 1px 5px;
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
  color: var(--text-faint);
  font-size: var(--fs-xs);
  line-height: 16px;
  background: var(--surface-2);
}
@media (max-width: 900px) {
  .search-input { width: 100%; }
  .shortcut-hint { display: none; }
}
</style>
