<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import HostQuickPopover from '@/components/HostQuickPopover.vue'
import { useWorkbenchStore } from '@/stores/workbench'
import { useUserStore } from '@/stores/user'
import { toggleLocale } from '@/i18n'
import { useTaskActivityStore } from '@/stores/taskActivity'

defineProps<{
  title: string
  targetDetail?: string
  inspectorVisible: boolean
  showInspector: boolean
}>()
const emit = defineEmits<{ action: [key: string]; 'workspace-command': [command: string] }>()
const workbench = useWorkbenchStore()
const quickVisible = ref(false)
const quickGroupId = ref<number | null>(null)
function openQuickConnect(groupId: number | null = null): void { quickGroupId.value = groupId; quickVisible.value = true }
defineExpose({ openQuickConnect })
const userStore = useUserStore()
const taskActivity = useTaskActivityStore()
const runningTasks = computed(() => taskActivity.runningTasks)
const runningTaskCount = computed(() => taskActivity.runningCount)
const taskPopoverVisible = ref(false)
let stopTaskPolling: (() => void) | null = null

onMounted(() => { stopTaskPolling = taskActivity.startPolling() })
watch(() => userStore.profile, () => { void taskActivity.refresh() })
watch(() => workbench.quickConnectRequested, requested => {
  if (!requested) return
  const groupId = workbench.consumeQuickConnectRequest()
  openQuickConnect(groupId)
}, { immediate: true })

onBeforeUnmount(() => {
  stopTaskPolling?.()
  stopTaskPolling = null
})

function openTaskCenter(): void {
  taskPopoverVisible.value = false
  emit('action', 'tasks')
}

const canQuickConnect = computed(() => userStore.canQuickConnect)
const recentSplitPageId = computed(() => [...workbench.pages].reverse().find(page => page.id !== workbench.activePage)?.id || null)

// The layout owns workspace mutations so keyboard, menu and other controls
// cannot implement slightly different versions of the same operation.
function switchWorkspace(command: string | number | object): void {
  emit('workspace-command', String(command))
}

function accountCommand(key: string): void {
  if (key === 'toggle-locale') { toggleLocale(); return }
  emit('action', key)
}

</script>

<template>
  <header class="unified-toolbar">
    <div class="toolbar-leading">
      <button class="toolbar-icon" type="button" :aria-label="$t('显示或隐藏侧边栏')" @click="emit('action', 'toggle-tree')">
        <el-icon :size="17"><Menu /></el-icon>
      </button>
      <span class="brand-mark" aria-hidden="true">H</span>
      <el-dropdown trigger="click" @command="switchWorkspace">
        <button type="button" class="toolbar-icon workspace-switcher" :aria-label="$t('切换工作区')"><el-icon :size="15"><Grid /></el-icon></button>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item v-for="workspace in workbench.workspaces" :key="workspace.id" :command="workspace.id" :disabled="workspace.id === workbench.activeWorkspaceId">
              {{ workspace.type === 'home' ? $t('工作台') : workspace.type === 'console' ? $t('控制台') : workspace.title }}
            </el-dropdown-item>
            <el-dropdown-item v-if="workbench.activeWorkspace?.closable" command="close-active-workspace" divided>{{ $t('关闭当前工作区') }}</el-dropdown-item>
            <el-dropdown-item command="split-vertical" :disabled="!recentSplitPageId">{{ $t('左右分屏') }}</el-dropdown-item>
            <el-dropdown-item command="split-horizontal" :disabled="!recentSplitPageId">{{ $t('上下分屏') }}</el-dropdown-item>
            <el-dropdown-item v-if="workbench.activeWorkspace?.splitPageIds" command="clear-split">{{ $t('退出分屏') }}</el-dropdown-item>
            <el-dropdown-item command="toggle-workarea">{{ workbench.workAreaCollapsed ? $t('展开工作区') : $t('最小化工作区') }}</el-dropdown-item>
            <el-dropdown-item command="reset-layout">{{ $t('重置布局') }}</el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
      <span class="toolbar-title-wrap"><span class="toolbar-title">{{ title }}</span><small v-if="targetDetail" class="toolbar-detail">{{ targetDetail }}</small></span>
    </div>

    <div class="toolbar-trailing">
      <button type="button" class="toolbar-icon command-trigger" :aria-label="$t('打开指令面板')" @click="emit('action', 'command')">
        <el-icon :size="16"><Search /></el-icon>
        <span>{{ $t('搜索') }}</span>
        <kbd>⌘K</kbd>
      </button>
      <el-popover v-if="runningTaskCount > 0" v-model:visible="taskPopoverVisible" placement="bottom-end" :width="300" trigger="click" :teleported="true" popper-class="task-status-popper">
        <template #reference>
          <button type="button" class="task-status-capsule" :aria-label="$t('{n} 个后台任务正在运行', { n: runningTaskCount })">
            <span class="task-status-dot" />{{ $t('{n} 运行中', { n: runningTaskCount }) }}
          </button>
        </template>
        <div class="task-status-popover">
          <div class="task-status-heading">{{ $t('后台任务') }}</div>
          <div v-for="task in runningTasks" :key="task.id" class="task-status-row">
            <span class="task-status-dot" />
            <span>{{ task.moduleName || $t('任务') }}</span>
            <small>{{ task.hostName || $t('全局') }}</small>
          </div>
          <button type="button" class="task-status-more" @click="openTaskCenter">{{ $t('打开任务中心') }} <el-icon><ArrowRight /></el-icon></button>
        </div>
      </el-popover>
      <HostQuickPopover v-if="canQuickConnect" v-model:visible="quickVisible" :default-group-id="quickGroupId" @saved="emit('action', 'host-saved')" />
      <button
        v-if="showInspector"
        type="button"
        class="toolbar-icon"
        :class="{ active: inspectorVisible }"
        :aria-label="$t('检查器')"
        :aria-pressed="inspectorVisible"
        @click="emit('action', 'toggle-inspector')"
      >
        <el-icon :size="16"><Operation /></el-icon>
      </button>
      <el-dropdown trigger="click" @command="accountCommand">
        <button type="button" class="toolbar-icon account-trigger" :aria-label="$t('账户菜单')">
          <el-icon :size="16"><User /></el-icon>
        </button>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item command="toggle-locale">{{ $t('切换语言') }}</el-dropdown-item>
            <el-dropdown-item command="change-password">{{ $t('修改密码') }}</el-dropdown-item>
            <el-dropdown-item command="logout" divided>{{ $t('退出登录') }}</el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
    </div>
  </header>
</template>

<style scoped>
.unified-toolbar {
  position: relative;
  z-index: var(--z-toolbar);
  display: flex;
  flex: none;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-4);
  height: var(--toolbar-h);
  padding: 0 var(--space-4);
  border-bottom: 1px solid var(--glass-border);
  background: var(--glass-chrome);
  color: var(--text-primary);
  -webkit-backdrop-filter: var(--glass-blur);
  backdrop-filter: var(--glass-blur);
  box-shadow: inset 0 1px 0 var(--glass-highlight), 0 1px 0 color-mix(in srgb, var(--border) 55%, transparent);
}
.toolbar-leading,
.toolbar-trailing {
  display: flex;
  align-items: center;
  min-width: 0;
  gap: var(--space-2);
}
.toolbar-trailing { justify-content: flex-end; gap: var(--space-1); }
.brand-mark {
  display: inline-flex;
  flex: none;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  border: 1px solid color-mix(in srgb, var(--brand) 24%, transparent);
  border-radius: var(--radius-md);
  background: var(--brand);
  color: var(--text-on-brand);
  font-size: 13px;
  font-weight: 750;
  letter-spacing: -0.04em;
}
.toolbar-title-wrap {
  display: flex;
  flex-direction: column;
  justify-content: center;
  min-width: 0;
  gap: 1px;
  padding-left: var(--space-1);
}
.toolbar-title {
  min-width: 0;
  overflow: hidden;
  color: var(--text-primary);
  font-size: var(--font-size-md);
  font-weight: 650;
  line-height: 1.25;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.toolbar-detail {
  overflow: hidden;
  color: var(--text-faint);
  font-size: var(--font-size-xs);
  line-height: 1.2;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.toolbar-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 7px;
  min-width: 32px;
  height: 32px;
  padding: 0 9px;
  border: 1px solid transparent;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-muted);
  cursor: pointer;
  font: inherit;
  font-size: var(--font-size-sm);
  transition: background var(--motion-fast) var(--ease-standard), color var(--motion-fast) var(--ease-standard), border-color var(--motion-fast) var(--ease-standard), transform var(--motion-fast) var(--ease-standard), box-shadow var(--motion-fast) var(--ease-standard);
}
.toolbar-icon:hover,
.toolbar-icon.active {
  border-color: var(--border-light);
  background: var(--surface-hover);
  color: var(--text-primary);
  box-shadow: 0 1px 2px color-mix(in srgb, var(--text-primary) 5%, transparent);
  transform: translateY(-1px);
}
.toolbar-icon:active { background: var(--surface-3); transform: translateY(0) scale(0.97); box-shadow: none; }
.task-status-capsule {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  height: 29px;
  padding: 0 10px;
  border: 1px solid var(--brand-border);
  border-radius: var(--radius-pill);
  background: var(--brand-soft);
  color: var(--brand);
  cursor: pointer;
  font: inherit;
  font-size: var(--font-size-xs);
  font-weight: 600;
  white-space: nowrap;
  transition: transform var(--motion-fast) var(--ease-standard), box-shadow var(--motion-fast) var(--ease-standard), background var(--motion-fast) var(--ease-standard);
}
.task-status-capsule:hover { transform: translateY(-1px); box-shadow: var(--shadow-1); }
.task-status-dot {
  width: 6px;
  height: 6px;
  flex: none;
  border-radius: var(--radius-pill);
  background: currentColor;
  box-shadow: 0 0 0 3px color-mix(in srgb, currentColor 14%, transparent);
}
.task-status-popover { display: flex; flex-direction: column; gap: var(--space-2); }
.task-status-heading { color: var(--text-primary); font-size: var(--font-size-md); font-weight: 650; }
.task-status-row { display: flex; align-items: center; gap: var(--space-2); min-width: 0; color: var(--text-regular); font-size: var(--font-size-sm); }
.task-status-row span:nth-child(2) { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.task-status-row small { margin-left: auto; overflow: hidden; color: var(--text-faint); font-size: var(--font-size-xs); text-overflow: ellipsis; white-space: nowrap; }
.task-status-more { display: flex; align-items: center; justify-content: center; gap: 5px; width: 100%; margin-top: 3px; padding: 9px; border: 0; border-top: var(--divider); background: transparent; color: var(--brand); cursor: pointer; font: inherit; font-size: var(--font-size-sm); }
.command-trigger kbd { padding: 2px 5px; border: 1px solid var(--border); border-radius: var(--radius-xs); background: var(--surface-2); color: var(--text-faint); font: 10px var(--font-mono); }
@media (max-width: 1050px) {
  .unified-toolbar { gap: var(--space-2); padding: 0 var(--space-3); }
  .command-trigger span, .command-trigger kbd { display: none; }
}
@media (max-width: 680px) {
  .unified-toolbar { padding: 0 var(--space-2); }
  .account-trigger { display: none; }
  .toolbar-title { max-width: 28vw; }
  .toolbar-detail { display: none; }
  .toolbar-leading { gap: var(--space-1); }
  .brand-mark { width: 24px; height: 24px; }
}
</style>
