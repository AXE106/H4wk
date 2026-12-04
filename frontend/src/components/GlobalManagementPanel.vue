<script setup lang="ts">
import { computed } from 'vue'
import { GLOBAL_NAV_GROUPS, PAGE_META, type PageKind } from '@/config/pages'
import { useWorkbenchStore } from '@/stores/workbench'

const workbench = useWorkbenchStore()

const visibleGroups = computed(() => GLOBAL_NAV_GROUPS
  .map(group => ({
    ...group,
    pages: group.pages.filter(kind => workbench.canOpen(kind))
  }))
  .filter(group => group.pages.length > 0))

const activeKind = computed(() => workbench.activeWorkspace?.type === 'console'
  ? workbench.pages.find(page => page.id === workbench.activePage)?.kind ?? null
  : null)

function openPage(kind: PageKind): void {
  workbench.openPage(kind)
}
</script>

<template>
  <div class="management-panel" aria-label="全局管理导航">
    <header class="management-heading">
      <span class="management-eyebrow">HAWK OPS</span>
      <h2>{{ $t('管理中心') }}</h2>
      <p>{{ $t('跨主机资源与系统管理') }}</p>
    </header>

    <nav class="management-nav">
      <section v-for="group in visibleGroups" :key="group.key" class="management-group">
        <h3>{{ $t(group.title) }}</h3>
        <button
          v-for="kind in group.pages"
          :key="kind"
          type="button"
          class="management-link"
          :class="{ active: activeKind === kind }"
          :aria-current="activeKind === kind ? 'page' : undefined"
          @click="openPage(kind)"
        >
          <el-icon :size="15"><component :is="PAGE_META[kind].icon" /></el-icon>
          <span>{{ $t(PAGE_META[kind].title) }}</span>
        </button>
      </section>
    </nav>

  </div>
</template>

<style scoped>
.management-panel { display: flex; flex: 1; flex-direction: column; width: 100%; min-width: 0; min-height: 0; height: auto; overflow: hidden; background: var(--surface-sidebar); animation: hawk-fade-up var(--motion-base) var(--ease-enter) both; }
.management-heading { padding: var(--space-5) var(--space-4) var(--space-4); border-bottom: var(--divider); }
.management-eyebrow { color: var(--text-faint); font-size: var(--font-size-2xs); font-weight: 700; letter-spacing: .1em; }
.management-heading h2 { margin: var(--space-2) 0 3px; color: var(--text-primary); font-size: var(--font-size-lg); font-weight: 650; }
.management-heading p { margin: 0; color: var(--text-faint); font-size: var(--font-size-xs); line-height: var(--line-height-relaxed); }
.management-nav { flex: 1; min-height: 0; overflow-y: auto; padding: var(--space-3) var(--space-2) var(--space-5); }
.management-group { margin: 0 0 var(--space-5); }
.management-group h3 { margin: 0; padding: 5px 10px 8px; color: var(--text-faint); font-size: var(--font-size-2xs); font-weight: 700; letter-spacing: .06em; text-transform: uppercase; }
.management-link { display: flex; align-items: center; gap: 10px; width: 100%; min-height: 36px; padding: 0 10px; border: 1px solid transparent; border-radius: var(--radius-sm); background: transparent; color: var(--text-muted); cursor: pointer; font: inherit; font-size: var(--font-size-sm); text-align: left; transition: background var(--motion-fast) var(--ease-standard), color var(--motion-fast) var(--ease-standard), transform var(--motion-fast) var(--ease-standard); }
.management-link + .management-link { margin-top: 2px; }
.management-link:hover { background: var(--surface-hover); color: var(--text-primary); transform: translateX(1px); }
.management-link.active { border-color: color-mix(in srgb, var(--brand) 12%, transparent); background: var(--brand-soft); color: var(--brand); font-weight: 620; }
.management-link span { min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
</style>
