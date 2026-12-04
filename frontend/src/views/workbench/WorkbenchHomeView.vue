<script setup lang="ts">
import { computed, onMounted } from 'vue'
import { useWorkbenchStore } from '@/stores/workbench'
import { useAlertStore } from '@/stores/alert'
import { useUserStore } from '@/stores/user'
import type { HostView } from '@/types'

const workbench = useWorkbenchStore()
const alertStore = useAlertStore()
const userStore = useUserStore()

const recentHosts = computed(() => workbench.recentHostIds
  .map(id => workbench.hostsById[id])
  .filter((host): host is HostView => Boolean(host))
  .slice(0, 8))
const pendingAlerts = computed(() => (alertStore.summary?.recent || [])
  .filter(item => item.status !== 'RESOLVED')
  .slice(0, 6))

function openAlerts(): void { workbench.openPage('alerts') }

function openRecentHost(host: HostView): void {
  workbench.openHostWorkspace(host)
}

onMounted(() => {
  if (userStore.can('alert:view')) void alertStore.load().catch(() => undefined)
})
</script>

<template>
  <main class="home-canvas">
    <header class="home-heading">
      <div class="home-eyebrow">HAWK OPS</div>
      <h1>{{ $t('工作台') }}</h1>
      <p>{{ $t('选择主机，继续上一次的运维工作。') }}</p>
    </header>

    <section class="home-section">
      <div class="section-heading"><h2>{{ $t('最近访问') }}</h2><span>{{ recentHosts.length }}</span></div>
      <div v-if="recentHosts.length" class="recent-list">
        <button v-for="host in recentHosts" :key="host.id" type="button" class="recent-row" @click="openRecentHost(host)">
          <span class="recent-state" :class="`status-${host.status || 'UNKNOWN'}`" />
          <span class="recent-name">{{ host.name }}</span>
          <code>{{ host.hostname }}:{{ host.port }}</code>
          <el-icon><ArrowRight /></el-icon>
        </button>
      </div>
      <div v-else class="section-empty">{{ $t('还没有最近访问的主机') }}</div>
    </section>

    <section v-if="userStore.can('alert:view')" class="home-section">
      <div class="section-heading">
        <h2>{{ $t('待处理异常') }}</h2>
        <button type="button" class="text-action" @click="openAlerts">{{ $t('查看全部') }}<el-icon><ArrowRight /></el-icon></button>
      </div>
      <div v-if="pendingAlerts.length" class="alert-list">
        <button v-for="event in pendingAlerts" :key="event.id" type="button" class="alert-row" @click="openAlerts">
          <span class="alert-mark" :class="`level-${event.level.toLowerCase()}`"><el-icon><WarningFilled /></el-icon></span>
          <span class="alert-message">{{ $localizeAlertMessage(event.message) }}</span>
          <span class="alert-host">{{ event.hostName || $t('全局') }}</span>
          <code>{{ new Date(event.triggeredAt).toLocaleString() }}</code>
        </button>
      </div>
      <div v-else class="section-empty">{{ $t('当前没有待处理异常') }}</div>
    </section>
  </main>
</template>

<style scoped>
.home-canvas { width: 100%; height: 100%; min-height: 0; overflow: auto; padding: clamp(28px, 5vw, 72px); background: var(--surface-1); }
.home-heading { margin-bottom: 48px; animation: hawk-fade-up var(--motion-slow) var(--ease-enter) both; }
.home-eyebrow { margin-bottom: 10px; color: var(--brand); font-size: 11px; font-weight: 700; letter-spacing: .12em; }
.home-heading h1 { margin: 0; color: var(--text-primary); font-size: 30px; line-height: 1.2; font-weight: 650; letter-spacing: -.035em; }
.home-heading p { margin: 10px 0 0; color: var(--text-muted); font-size: 13px; }
.home-section { width: min(820px, 100%); margin-bottom: 36px; animation: hawk-fade-up var(--motion-slow) var(--ease-enter) both; }
.home-section:nth-of-type(2) { animation-delay: 45ms; }
.section-heading { display: flex; align-items: center; justify-content: space-between; gap: 12px; margin-bottom: 12px; }
.section-heading h2 { margin: 0; color: var(--text-primary); font-size: 15px; font-weight: 650; }
.section-heading > span { color: var(--text-faint); font: 11px var(--font-mono); }
.recent-list, .alert-list { display: flex; flex-direction: column; gap: 3px; }
.recent-row, .alert-row { width: 100%; min-height: 47px; display: flex; align-items: center; gap: 12px; padding: 8px 4px; border: 0; border-radius: 9px; background: transparent; color: var(--text-regular); font: inherit; text-align: left; cursor: pointer; }
.recent-row, .alert-row { transition: background var(--motion-fast) var(--ease-standard), transform var(--motion-fast) var(--ease-standard); }
.recent-row:hover, .alert-row:hover { background: var(--surface-2); transform: translateX(2px); }
.recent-state { width: 8px; height: 8px; flex: none; border-radius: 50%; background: var(--text-faint); }
.status-ONLINE { background: var(--success); }
.status-OFFLINE, .status-DEAD { background: var(--danger); }
.recent-name { min-width: 100px; color: var(--text-primary); font-size: 13px; font-weight: 550; }
.recent-row code, .alert-row code { margin-left: auto; color: var(--text-faint); font: 11px var(--font-mono); white-space: nowrap; }
.recent-row > .el-icon { color: var(--text-faint); }
.alert-mark { width: 24px; height: 24px; flex: none; display: grid; place-items: center; border-radius: 7px; color: var(--warning); background: var(--warning-soft); }
.alert-mark.level-critical, .alert-mark.level-error { color: var(--danger); background: var(--danger-soft); }
.alert-message { flex: 1; min-width: 0; overflow: hidden; color: var(--text-regular); font-size: 12px; text-overflow: ellipsis; white-space: nowrap; }
.alert-host { max-width: 150px; overflow: hidden; color: var(--text-muted); font-size: 11px; text-overflow: ellipsis; white-space: nowrap; }
.text-action { display: inline-flex; align-items: center; gap: 4px; border: 0; background: transparent; color: var(--brand); font: inherit; font-size: 12px; cursor: pointer; }
.section-empty { padding: 18px 4px; color: var(--text-faint); font-size: 12px; }
@media (max-width: 680px) { .home-canvas { padding: 28px 18px; } .home-heading { margin-bottom: 32px; } .alert-host { display: none; } .recent-row code { max-width: 40%; overflow: hidden; text-overflow: ellipsis; } }
</style>
