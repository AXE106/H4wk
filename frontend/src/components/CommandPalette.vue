<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { useWorkbenchStore } from '@/stores/workbench'
import { useUserStore } from '@/stores/user'
import { COMMAND_PAGE_KINDS, HOST_OPERATION_ACTIONS, PAGE_META, SPECIAL_COMMAND_ACTIONS } from '@/config/pages'
import type { HostView } from '@/types'
import { t } from '@/i18n'

const visible = defineModel<boolean>({ default: false })
const emit = defineEmits<{ select: [key: string, host?: HostView] }>()
const workbench = useWorkbenchStore()
const userStore = useUserStore()
const keyword = ref('')
const inputRef = ref<HTMLInputElement | null>(null)
const hosts = computed(() => Object.values(workbench.hostsById))
const activeIndex = ref(0)

interface PaletteEntry {
  key: string
  label: string
  icon: string
  detail?: string
  host?: HostView
}

const query = computed(() => keyword.value.trim().toLocaleLowerCase())

const hostActions = computed<PaletteEntry[]>(() => {
  const target = workbench.activeTarget
  if (!target) return []
  return HOST_OPERATION_ACTIONS
    .filter(action => action.surfaces.includes('command'))
    .map(action => ({ action, availability: workbench.getHostActionAvailability(action, target.hostId) }))
    .filter(item => item.availability === 'available' || item.availability === 'session-required')
    .filter(item => !query.value || t(item.action.title).toLocaleLowerCase().includes(query.value) || item.action.key.includes(query.value))
    .map(({ action, availability }) => ({
      key: action.key,
      label: t(action.title),
      icon: action.icon,
      detail: availability === 'session-required' ? t('需要先建立 SSH 会话') : undefined
    }))
})

const quickActions = computed<PaletteEntry[]>(() => {
  const special = SPECIAL_COMMAND_ACTIONS
    .filter(action => action.key !== 'quick-connect' || userStore.canQuickConnect)
    .filter(action => !query.value || t(action.title).toLocaleLowerCase().includes(query.value) || action.key.includes(query.value))
    .map(action => ({ key: action.key, label: t(action.title), icon: action.icon }))

  const home = COMMAND_PAGE_KINDS
    .filter(kind => PAGE_META[kind].scope === 'home' && workbench.canOpen(kind))
    .map(kind => ({ key: kind, label: t('返回工作台'), icon: PAGE_META[kind].icon }))
    .filter(item => !query.value || item.label.toLocaleLowerCase().includes(query.value) || item.key.includes(query.value))
  return [...special, ...home]
})

const globalActions = computed<PaletteEntry[]>(() => COMMAND_PAGE_KINDS
  .filter(kind => PAGE_META[kind].scope === 'global' && workbench.canOpen(kind))
  .map(kind => ({ key: kind, label: t(PAGE_META[kind].title), icon: PAGE_META[kind].icon }))
  .filter(item => !query.value || item.label.toLocaleLowerCase().includes(query.value) || item.key.includes(query.value)))

function hostMatches(host: HostView, q: string): boolean {
  const haystack = [host.name, host.hostname, host.username, host.tags, host.groupName]
    .filter(Boolean).join(' ').toLocaleLowerCase()
  return q.split(/\s+/).every(token => haystack.includes(token))
}

const hostResults = computed<PaletteEntry[]>(() => {
  if (!userStore.can('host:view')) return []
  const source = hosts.value
  const matches = query.value
    ? source.filter(host => hostMatches(host, query.value))
    : workbench.recentHostIds
      .map(id => source.find(host => host.id === id))
      .filter((host): host is HostView => Boolean(host))
  return matches.slice(0, 8).map(host => ({
    key: `host:${host.id}`,
    label: host.name,
    icon: 'Monitor',
    detail: `${host.hostname}:${host.port} · ${t(host.status)}`,
    host
  }))
})

const resultItems = computed(() => [...hostResults.value, ...hostActions.value, ...quickActions.value, ...globalActions.value])

watch(visible, async (open) => {
  if (open) {
    keyword.value = ''
    activeIndex.value = 0
    await nextTick()
    inputRef.value?.focus()
  }
})
watch(resultItems, () => { activeIndex.value = 0 })

function choose(item: PaletteEntry): void {
  visible.value = false
  if (item.host) emit('select', 'select-host', item.host)
  else emit('select', item.key)
}

function onKeydown(event: KeyboardEvent): void {
  event.stopPropagation()
  if (event.key === 'Escape') {
    visible.value = false
    return
  }
  if (event.key === 'ArrowDown') {
    event.preventDefault()
    activeIndex.value = Math.min(activeIndex.value + 1, Math.max(0, resultItems.value.length - 1))
    return
  }
  if (event.key === 'ArrowUp') {
    event.preventDefault()
    activeIndex.value = Math.max(0, activeIndex.value - 1)
    return
  }
  if (event.key === 'Enter' && resultItems.value.length) {
    event.preventDefault()
    choose(resultItems.value[activeIndex.value])
  }
}
</script>

<template>
  <Teleport to="body">
    <Transition name="palette">
      <div v-if="visible" class="command-backdrop" @mousedown.self="visible = false" @keydown="onKeydown">
      <section class="command-palette" role="dialog" aria-modal="true" :aria-label="$t('指令面板')">
        <div class="command-search">
          <el-icon :size="18"><Search /></el-icon>
          <input ref="inputRef" v-model="keyword" :placeholder="$t('搜索主机、功能或操作…')" @keydown="onKeydown" />
          <kbd>ESC</kbd>
        </div>
        <div class="command-list">
          <template v-if="hostResults.length">
            <div class="command-section-title">{{ query ? $t('主机资产') : $t('最近访问') }}</div>
            <button
              v-for="item in hostResults"
              :key="item.key"
              type="button"
              class="command-item"
              :class="{ active: resultItems[activeIndex]?.key === item.key }"
              @mouseenter="activeIndex = resultItems.findIndex(result => result.key === item.key)"
              @click="choose(item)"
            >
              <span class="command-icon host"><el-icon :size="15"><component :is="item.icon" /></el-icon></span>
              <span class="command-label">{{ item.label }}<small v-if="item.detail">{{ item.detail }}</small></span>
              <el-icon class="command-arrow" :size="13"><ArrowUpRight /></el-icon>
            </button>
          </template>
          <template v-if="hostActions.length">
            <div class="command-section-title">{{ $t('当前主机') }}</div>
            <button
              v-for="item in hostActions"
              :key="item.key"
              type="button"
              class="command-item"
              :class="{ active: resultItems[activeIndex]?.key === item.key }"
              @mouseenter="activeIndex = resultItems.findIndex(result => result.key === item.key)"
              @click="choose(item)"
            >
              <span class="command-icon"><el-icon :size="15"><component :is="item.icon" /></el-icon></span>
              <span class="command-label">{{ item.label }}<small v-if="item.detail">{{ item.detail }}</small></span>
              <el-icon class="command-arrow" :size="13"><ArrowUpRight /></el-icon>
            </button>
          </template>
          <template v-if="quickActions.length">
            <div class="command-section-title">{{ $t('快速操作') }}</div>
            <button
              v-for="item in quickActions"
              :key="item.key"
              type="button"
              class="command-item"
              :class="{ active: resultItems[activeIndex]?.key === item.key }"
              @mouseenter="activeIndex = resultItems.findIndex(result => result.key === item.key)"
              @click="choose(item)"
            >
              <span class="command-icon"><el-icon :size="15"><component :is="item.icon" /></el-icon></span>
              <span class="command-label">{{ item.label }}</span>
              <el-icon class="command-arrow" :size="13"><ArrowUpRight /></el-icon>
            </button>
          </template>
          <template v-if="globalActions.length">
            <div class="command-section-title">{{ $t('全局管理') }}</div>
            <button
              v-for="item in globalActions"
              :key="item.key"
              type="button"
              class="command-item"
              :class="{ active: resultItems[activeIndex]?.key === item.key }"
              @mouseenter="activeIndex = resultItems.findIndex(result => result.key === item.key)"
              @click="choose(item)"
            >
              <span class="command-icon"><el-icon :size="15"><component :is="item.icon" /></el-icon></span>
              <span class="command-label">{{ item.label }}</span>
              <el-icon class="command-arrow" :size="13"><ArrowUpRight /></el-icon>
            </button>
          </template>
          <div v-if="!resultItems.length" class="command-empty">
            {{ $t('没有匹配的操作') }}
          </div>
        </div>
        <footer class="command-footer"><span>↑ ↓ {{ $t('选择') }}</span><span>{{ $t('回车打开') }}</span><span>⌘K</span></footer>
      </section>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.command-backdrop { position: fixed; inset: 0; z-index: var(--z-command); display: flex; justify-content: center; align-items: flex-start; padding: min(16vh, 132px) 18px 24px; background: rgba(8, 16, 28, .42); -webkit-backdrop-filter: blur(5px); backdrop-filter: blur(5px); }
.command-palette { display: flex; flex-direction: column; width: min(600px, 100%); max-height: min(660px, 74vh); overflow: hidden; border: 1px solid var(--glass-border); border-radius: var(--radius-xl); background: var(--glass-overlay); -webkit-backdrop-filter: var(--glass-blur-strong); backdrop-filter: var(--glass-blur-strong); box-shadow: var(--glass-shadow), inset 0 1px 0 var(--glass-highlight); transform-origin: top center; }
.palette-enter-active, .palette-leave-active { transition: opacity var(--motion-base) var(--ease-standard); }
.palette-enter-active .command-palette, .palette-leave-active .command-palette { transition: opacity var(--motion-base) var(--ease-enter), transform var(--motion-base) var(--ease-enter); }
.palette-enter-from, .palette-leave-to { opacity: 0; }
.palette-enter-from .command-palette, .palette-leave-to .command-palette { opacity: 0; transform: translate3d(0, -9px, 0) scale(.985); }
.command-search { display: flex; flex: none; align-items: center; gap: var(--space-3); height: 60px; padding: 0 var(--space-5); border-bottom: var(--divider); color: var(--text-muted); }
.command-search input { flex: 1; min-width: 0; border: 0; outline: 0; background: transparent; color: var(--text-primary); font: inherit; font-size: var(--font-size-lg); }
.command-search kbd, .command-footer span { color: var(--text-faint); font: var(--font-size-2xs) var(--font-mono); }
.command-list { overflow-y: auto; padding: var(--space-2); }
.command-section-title { padding: 10px 11px 6px; color: var(--text-faint); font-size: var(--font-size-2xs); font-weight: 700; letter-spacing: .06em; text-transform: uppercase; }
.command-item { display: flex; align-items: center; gap: var(--space-3); width: 100%; min-height: 46px; padding: 7px 10px; border: 1px solid transparent; border-radius: var(--radius-md); background: transparent; color: var(--text-regular); cursor: pointer; font: inherit; text-align: left; transition: background var(--motion-fast) var(--ease-standard), border-color var(--motion-fast) var(--ease-standard), color var(--motion-fast) var(--ease-standard), transform var(--motion-fast) var(--ease-standard); }
.command-item:hover, .command-item.active { border-color: color-mix(in srgb, var(--brand) 15%, transparent); background: var(--brand-soft); color: var(--text-primary); transform: translateX(2px); }
.command-icon { display: grid; place-items: center; width: 30px; height: 30px; flex: none; border: 1px solid var(--border-light); border-radius: var(--radius-sm); background: var(--surface-2); color: var(--text-muted); }
.command-icon.host { background: var(--surface-3); }
.command-label { flex: 1; min-width: 0; font-size: var(--font-size-sm); font-weight: 550; }
.command-label small { display: block; overflow: hidden; margin-top: 3px; color: var(--text-faint); font: var(--font-size-2xs) var(--font-mono); text-overflow: ellipsis; white-space: nowrap; }
.command-arrow { color: var(--text-faint); }
.command-empty { padding: var(--space-8) var(--space-3); color: var(--text-faint); font-size: var(--font-size-sm); text-align: center; }
.command-footer { display: flex; justify-content: flex-end; gap: var(--space-4); padding: 11px var(--space-5); border-top: var(--divider); background: var(--surface-2); }
@media (prefers-reduced-transparency: reduce) { .command-backdrop { -webkit-backdrop-filter: none; backdrop-filter: none; } .command-palette { background: var(--surface-overlay); -webkit-backdrop-filter: none; backdrop-filter: none; } }
@media (max-width: 620px) { .command-backdrop { padding: 8vh 12px 16px; } .command-palette { max-height: 82vh; } }
</style>
