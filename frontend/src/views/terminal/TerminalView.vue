<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Terminal } from '@xterm/xterm'
import { FitAddon } from '@xterm/addon-fit'
import '@xterm/xterm/css/xterm.css'
import { closeSession, listActiveSessions, reconnectSession } from '@/api/session'
import { useThemeStore } from '@/stores/theme'
import { useWorkbenchStore } from '@/stores/workbench'
import { TOKEN_KEY } from '@/utils/request'
import { t, localizeMessage } from '@/i18n'
import type { SessionView, TerminalServerMessage } from '@/types'

const props = withDefaults(defineProps<{
  embedded?: boolean
  sessionUuid?: string | null
}>(), {
  embedded: false,
  sessionUuid: null
})

const emit = defineEmits<{ closed: [] }>()

const route = useRoute()
const themeStore = useThemeStore()
const workbench = useWorkbenchStore()
const container = ref<HTMLElement | null>(null)
const connectionState = ref<'idle' | 'connecting' | 'connected' | 'closed' | 'error'>('idle')

const terminalTheme = {
  dark: {
    background: '#172230', foreground: '#c5cfdb', cursor: '#8db2ff',
    black: '#718096', red: '#f08a8e', green: '#65d3a5', yellow: '#efbd67',
    blue: '#8db2ff', magenta: '#ac9ae8', cyan: '#69c5d0', white: '#e8edf3'
  },
  light: {
    background: '#ffffff', foreground: '#253244', cursor: '#3168d8',
    black: '#526174', red: '#b83c45', green: '#187a54', yellow: '#a56d16',
    blue: '#3168d8', magenta: '#8068c8', cyan: '#278b9b', white: '#fbfcfe'
  }
} as const

let term: Terminal | null = null
let fitAddon: FitAddon | null = null
let socket: WebSocket | null = null
let sessionInfo: SessionView | null = null
let heartbeat: number | undefined
let resizeObserver: ResizeObserver | null = null

const sessionId = () => props.sessionUuid || String(route.query.session || '')

const stateText = computed(() => ({
  idle: t('未连接'),
  connecting: t('连接中'),
  connected: t('已连接'),
  closed: t('已断开'),
  error: t('连接失败')
}[connectionState.value]))

function writeLine(text: string): void {
  term?.writeln(text.replace(/\r?\n/g, '\r\n'))
}

async function loadSession(): Promise<void> {
  const uuid = sessionId()
  if (!uuid) {
    writeLine('\x1b[31m' + t('未选择会话，请先在会话表创建会话。') + '\x1b[0m')
    connectionState.value = 'idle'
    return
  }
  try {
    const sessions = await listActiveSessions()
    workbench.setActiveSessions(sessions)
    sessionInfo = sessions.find(s => s.uuid === uuid) || null
    if (!sessionInfo) {
      writeLine('\x1b[31m' + t('会话不存在或已关闭。') + '\x1b[0m')
      connectionState.value = 'closed'
      return
    }
    connect()
  } catch {
    writeLine('\x1b[31m' + t('无法加载会话。') + '\x1b[0m')
    connectionState.value = 'error'
  }
}

function connect(): void {
  const token = localStorage.getItem(TOKEN_KEY)
  const uuid = sessionId()
  if (!token || !uuid) return

  connectionState.value = 'connecting'
  const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
  const configured = (import.meta.env.VITE_API_BASE_URL as string | undefined) || '/api'
  const apiHost = configured.startsWith('http') ? new URL(configured).host : window.location.host
  // WebSocket endpoint is registered at /ws/terminal (outside the /api REST prefix).
  const url = `${protocol}//${apiHost}/ws/terminal/${uuid}?token=${encodeURIComponent(token)}`

  socket = new WebSocket(url)
  socket.binaryType = 'arraybuffer'

  socket.onopen = () => {
    connectionState.value = 'connected'
    writeLine('\x1b[32m' + t('已连接到 {name}', { name: sessionInfo?.hostName || uuid }) + '\x1b[0m')
    fitAddon?.fit()
    sendResize()
  }

  socket.onmessage = (event: MessageEvent<string>) => {
    try {
      const msg = JSON.parse(event.data) as TerminalServerMessage
      if (msg.type === 'output' && msg.data) {
        term?.write(msg.data)
      } else if (msg.type === 'status') {
        if (msg.data === 'disconnected') {
          connectionState.value = 'closed'
          writeLine('\r\n\x1b[33m' + t('会话已断开。') + '\x1b[0m')
        }
      } else if (msg.type === 'error') {
        writeLine('\r\n\x1b[31m' + (localizeMessage(msg.data) || t('终端错误')) + '\x1b[0m')
      } else if (msg.type === 'resize') {
        fitAddon?.fit()
      }
    } catch {
      term?.write(event.data)
    }
  }

  socket.onclose = () => {
    if (connectionState.value !== 'closed') connectionState.value = 'closed'
    writeLine('\r\n\x1b[33m' + t('WebSocket 已关闭。') + '\x1b[0m')
    if (term) term.options.disableStdin = true
  }

  socket.onerror = () => {
    connectionState.value = 'error'
    writeLine('\r\n\x1b[31m' + t('WebSocket 连接失败。') + '\x1b[0m')
  }
}

function send(type: string, payload: Record<string, unknown> = {}): void {
  if (socket && socket.readyState === WebSocket.OPEN) {
    socket.send(JSON.stringify({ type, ...payload }))
  }
}

function sendResize(): void {
  if (term) {
    send('resize', { cols: term.cols, rows: term.rows })
  }
}

async function disconnect(): Promise<void> {
  try {
    await ElMessageBox.confirm(t('确定断开当前 SSH 会话吗？未提交的操作将丢失。'), t('断开连接'), { type: 'warning' })
  } catch {
    return
  }
  const closing = sessionId()
  if (socket) {
    socket.close()
    socket = null
  }
  if (closing) {
    try {
      await closeSession(closing)
      workbench.closeSessionPages(closing)
      ElMessage.success(t('会话已关闭'))
    } catch {
      // 由拦截器统一处理
    }
  }
  connectionState.value = 'closed'
  if (props.embedded) {
    emit('closed')
    return
  }
  workbench.openPage('sessions')
}

async function reconnect(): Promise<void> {
  const uuid = sessionId()
  if (!uuid) {
    ElMessage.warning(t('请先选择会话'))
    return
  }
  socket?.close()
  socket = null
  term?.reset()
  if (term) term.options.disableStdin = false
  connectionState.value = 'connecting'
  writeLine('\x1b[36m' + t('正在重新连接...') + '\x1b[0m')
  try {
    // 服务端需要重建已经失效的 SSH shell 通道，否则只是重复连上死通道。
    sessionInfo = await reconnectSession(uuid)
    connect()
  } catch {
    connectionState.value = 'error'
    writeLine('\r\n\x1b[31m' + t('会话已失效，请在会话列表新建会话。') + '\x1b[0m')
    ElMessage.error(t('会话已失效，请新建会话'))
  }
}

function onResize(): void {
  fitAddon?.fit()
  sendResize()
}

onMounted(() => {
  term = new Terminal({
    fontFamily: 'Consolas, "Courier New", monospace',
    fontSize: 14,
    cursorBlink: true,
    cursorStyle: 'bar',
    convertEol: false,
    theme: terminalTheme[themeStore.mode]
  })
  fitAddon = new FitAddon()
  term.loadAddon(fitAddon)
  if (container.value) {
    term.open(container.value)
    fitAddon.fit()
  }
  term.onData(data => send('input', { data }))
  window.addEventListener('resize', onResize)
  if (container.value && typeof ResizeObserver !== 'undefined') {
    resizeObserver = new ResizeObserver(() => onResize())
    resizeObserver.observe(container.value)
  }
  heartbeat = window.setInterval(() => send('ping'), 30000)
  void loadSession()
})

watch(() => themeStore.mode, (mode) => {
  if (term) term.options.theme = terminalTheme[mode]
})

watch(() => props.sessionUuid, (value, old) => {
  if (!value || value === old) return
  socket?.close()
  socket = null
  sessionInfo = null
  term?.reset()
  if (term) term.options.disableStdin = false
  void loadSession()
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', onResize)
  resizeObserver?.disconnect()
  if (heartbeat) window.clearInterval(heartbeat)
  socket?.close()
  term?.dispose()
})
</script>

<template>
  <div class="terminal-page" :class="{ embedded }">
    <div v-if="!embedded" class="terminal-toolbar">
      <div>
        <h2 class="page-title">{{ $t('终端') }}</h2>
        <div class="terminal-context">{{ sessionInfo?.hostName || $t('未选择会话') }}<span v-if="sessionInfo?.hostname"> · {{ sessionInfo.hostname }}</span><span class="context-state">{{ stateText }}</span></div>
      </div>
      <div class="toolbar-actions">
        <el-button
          v-if="connectionState === 'closed' || connectionState === 'error'"
          type="primary"
          plain
          @click="reconnect"
        >
          <el-icon><RefreshRight /></el-icon>{{ $t('重连') }}
        </el-button>
        <el-button v-if="connectionState === 'error'" link @click="workbench.requestNewSession()">{{ $t('新建会话') }}</el-button>
        <el-button type="danger" plain @click="disconnect">
          <el-icon><CircleClose /></el-icon>{{ $t('断开连接') }}
        </el-button>
      </div>
    </div>
    <div v-else class="terminal-mini">
      <div class="connection">
        <span class="conn-dot" :class="'conn-' + connectionState" />
        <span class="conn-host">{{ sessionInfo?.hostName || $t('未绑定会话') }}</span>
        <span class="conn-addr">{{ sessionInfo?.hostname || '' }}</span>
        <span class="conn-state">{{ stateText }}</span>
      </div>
      <div class="mini-actions">
        <el-button
          v-if="connectionState === 'closed' || connectionState === 'error'"
          size="small"
          type="primary"
          plain
          @click="reconnect"
        >
          <el-icon><RefreshRight /></el-icon>{{ $t('重连') }}
        </el-button>
        <el-button v-if="connectionState === 'error'" size="small" link @click="workbench.requestNewSession()">{{ $t('新建会话') }}</el-button>
        <el-button size="small" type="danger" plain @click="disconnect">
          <el-icon><CircleClose /></el-icon>{{ $t('断开') }}
        </el-button>
      </div>
    </div>
    <div ref="container" class="terminal-container" />
  </div>
</template>

<style scoped>
.terminal-page { display: flex; flex-direction: column; height: 100%; min-height: 0; gap: var(--space-3); padding: var(--space-3); }
.terminal-page.embedded { padding: 0; gap: 0; }
.terminal-toolbar { display: flex; justify-content: space-between; align-items: center; gap: var(--space-3); }
.terminal-context { margin-top: 5px; color: var(--text-muted); font-size: var(--fs-sm); }
.context-state { margin-left: var(--space-2); color: var(--text-faint); }
.toolbar-actions { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.terminal-mini {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  padding: var(--space-2) var(--space-3);
  border-bottom: 1px solid var(--border-light);
  background: var(--surface-2);
  flex-wrap: wrap;
}
.connection { display: flex; align-items: center; gap: var(--space-2); min-width: 0; font-size: var(--fs-sm); }
.conn-dot { width: 8px; height: 8px; border-radius: 50%; background: var(--text-faint); flex: none; }
.conn-connected { background: var(--success); }
.conn-connecting { background: var(--warning); }
.conn-closed, .conn-error { background: var(--danger); }
.conn-host { font-weight: 600; color: var(--text-primary); }
.conn-addr { color: var(--text-faint); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.conn-state { color: var(--text-muted); }
.mini-actions { display: flex; align-items: center; gap: 6px; }
.terminal-container {
  flex: 1;
  min-height: 0;
  background: var(--app-bg);
  border: 1px solid var(--border);
  border-radius: var(--radius-sm);
  padding: var(--space-2);
  overflow: hidden;
}
.embedded .terminal-container { border-radius: 0; border-left: none; border-right: none; border-bottom: none; }
</style>
