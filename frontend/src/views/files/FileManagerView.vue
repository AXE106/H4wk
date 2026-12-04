<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listCredentials } from '@/api/credential'
import { fileApi } from '@/api/operations'
import type { DirectoryListing, FileEntry, CredentialView } from '@/types'
import { TOKEN_KEY } from '@/utils/request'
import { t, localizeMessage } from '@/i18n'
import { useUserStore } from '@/stores/user'
import { useWorkbenchStore } from '@/stores/workbench'


const props = withDefaults(defineProps<{
  embedded?: boolean
  targetHostId?: number | null
}>(), {
  embedded: false,
  targetHostId: null
})

const userStore = useUserStore()
const workbench = useWorkbenchStore()
const canEdit = computed(() => userStore.can('file:edit'))
const hosts = computed(() => Object.values(workbench.hostsById))
const credentials = ref<CredentialView[]>([])
const hostId = computed(() => props.targetHostId ?? workbench.selectedHostId)
const credentialId = ref<number | null>(null)
const currentPath = ref('/')
const listing = ref<DirectoryListing>({ path: '/', entries: [], total: 0 })
const loading = ref(false)



const renameVisible = ref(false)
const renameForm = reactive({ oldPath: '', name: '' })
const mkdirVisible = ref(false)
const mkdirForm = reactive({ name: '' })
const editorVisible = ref(false)
const editorForm = reactive({ path: '', content: '', truncated: false })
let listingRequestId = 0

function isDir(row: FileEntry): boolean { return row.type === 'DIR' }

/** 文件类型映射通过 t() 取值，切换语言后重新渲染即会更新。 */
function fileTypeText(row: FileEntry): string {
  return isDir(row) ? t('目录') : (row.type === 'LINK' ? t('链接') : t('文件'))
}

/** 目录导航只使用当前 listing 的真实数据，不引入额外接口或模拟数据。 */
const dirEntries = computed(() => listing.value.entries.filter(isDir))
const pathSegments = computed(() => currentPath.value.split('/').filter(Boolean).map((name, index, parts) => ({
  name,
  path: '/' + parts.slice(0, index + 1).join('/')
})))

function openPath(path: string): void {
  currentPath.value = path
  void load()
}

function fmtSize(v: number): string {
  if (v <= 0) return '-'
  const units = ['B', 'KB', 'MB', 'GB', 'TB']
  let i = 0, x = v
  while (x >= 1024 && i < units.length - 1) { x /= 1024; i++ }
  return `${x.toFixed(1)} ${units[i]}`
}

async function onHostChange(auto = false): Promise<void> {
  // 使旧主机尚未完成的目录请求失效，防止结果覆盖新主机目录。
  listingRequestId++
  loading.value = false
  credentialId.value = null
  credentials.value = []
  currentPath.value = '/'
  if (!hostId.value) return
  const selectedHostId = hostId.value
  try {
    const items = await listCredentials(selectedHostId)
    if (hostId.value !== selectedHostId) return
    credentials.value = items
  } catch {
    if (hostId.value === selectedHostId) credentials.value = []
  }
  if (auto && hostId.value === selectedHostId) await load()
}

async function load(): Promise<void> {
  if (!hostId.value) return
  const requestId = ++listingRequestId
  const requestedHost = hostId.value
  const requestedCredential = credentialId.value
  const requestedPath = currentPath.value
  loading.value = true
  try {
    const result = await fileApi.list(requestedHost, requestedCredential, requestedPath)
    if (requestId !== listingRequestId || requestedHost !== hostId.value || requestedCredential !== credentialId.value || requestedPath !== currentPath.value) return
    listing.value = result
  } catch { /* 由拦截器处理 */ }
  finally {
    if (requestId === listingRequestId) loading.value = false
  }
}

function enterDir(row: FileEntry): void {
  currentPath.value = row.path
  void load()
}

function goParent(): void {
  if (currentPath.value === '/') return
  const parts = currentPath.value.split('/').filter(Boolean)
  parts.pop()
  currentPath.value = '/' + parts.join('/')
  void load()
}

function goRoot(): void { currentPath.value = '/'; void load() }

function openMkdir(): void { mkdirForm.name = ''; mkdirVisible.value = true }

async function submitMkdir(): Promise<void> {
  if (!hostId.value || !mkdirForm.name.trim()) return
  try {
    const r = await fileApi.mkdir(hostId.value, credentialId.value, currentPath.value, mkdirForm.name.trim())
    ElMessage.success(localizeMessage(r.message))
    mkdirVisible.value = false
    await load()
  } catch { /* 由拦截器处理 */ }
}

function openRename(row: FileEntry): void {
  renameForm.oldPath = row.path
  renameForm.name = row.name
  renameVisible.value = true
}

async function submitRename(): Promise<void> {
  if (!hostId.value || !renameForm.name.trim()) return
  const parts = renameForm.oldPath.split('/')
  parts.pop()
  const parent = parts.join('/') || '/'
  const target = parent === '/' ? '/' + renameForm.name.trim() : parent + '/' + renameForm.name.trim()
  try {
    const r = await fileApi.rename(hostId.value, credentialId.value, renameForm.oldPath, target)
    ElMessage.success(localizeMessage(r.message))
    renameVisible.value = false
    await load()
  } catch { /* 由拦截器处理 */ }
}

async function remove(row: FileEntry): Promise<void> {
  try {
    const typeText = isDir(row) ? t('目录') : t('文件')
    await ElMessageBox.confirm(
      t('确定删除{type}「{name}」吗？', { type: typeText, name: row.name }),
      t('警告'),
      { type: 'warning' }
    )
    if (!hostId.value) return
    const r = await fileApi.remove(hostId.value, credentialId.value, row.path)
    ElMessage.success(localizeMessage(r.message))
    await load()
  } catch { /* 已取消或由拦截器处理 */ }
}

async function openEditor(row: FileEntry): Promise<void> {
  if (!hostId.value) return
  if (row.size > 512 * 1024) {
    ElMessage.warning(t('文件超过 512KB，仅可下载查看'))
    return
  }
  try {
    const c = await fileApi.read(hostId.value, credentialId.value, row.path)
    editorForm.path = c.path
    editorForm.content = c.content
    editorForm.truncated = c.truncated
    if (c.truncated) ElMessage.warning(t('文件超过 512KB，仅可下载查看'))
    editorVisible.value = true
  } catch { /* 由拦截器处理 */ }
}

async function saveEditor(): Promise<void> {
  if (!hostId.value) return
  try {
    const r = await fileApi.write(hostId.value, credentialId.value, editorForm.path, editorForm.content)
    ElMessage.success(localizeMessage(r.message))
    editorVisible.value = false
    await load()
  } catch { /* 由拦截器处理 */ }
}

function download(row: FileEntry): void {
  if (!hostId.value) return
  const token = localStorage.getItem(TOKEN_KEY)
  const url = fileApi.downloadUrl(hostId.value, credentialId.value, row.path)
  fetch(url, { headers: { Authorization: `Bearer ${token}` } })
    .then(r => { if (!r.ok) throw new Error(t('下载失败')); return r.blob() })
    .then(blob => {
      const a = document.createElement('a')
      a.href = URL.createObjectURL(blob)
      a.download = row.name
      a.click()
      URL.revokeObjectURL(a.href)
    })
    .catch(() => ElMessage.error(t('下载失败')))
}

async function handleUpload(options: any): Promise<void> {
  if (!hostId.value) return
  const file = options.file as File
  const token = localStorage.getItem(TOKEN_KEY)
  const body = new FormData()
  body.append('file', file)
  try {
    const resp = await fetch(fileApi.uploadUrl(hostId.value, credentialId.value, currentPath.value), {
      method: 'POST', headers: { Authorization: `Bearer ${token}` }, body
    })
    const json = await resp.json()
    if (!resp.ok || json.code !== 200) throw new Error(localizeMessage(json.message) || t('上传失败'))
    ElMessage.success(localizeMessage(json.data.message) || t('上传成功'))
    await load()
  } catch (e: any) {
    ElMessage.error(localizeMessage(e.message) || t('上传失败'))
  }
}

function selectHost(id: number): void {
  const host = workbench.hostsById[id]
  workbench.selectHostContext(host || { id }, workbench.getPreferredSessionUuid(id))
}

watch(hostId, (id, previous) => {
  if (id && id !== previous) void onHostChange(true)
})

onMounted(() => { if (hostId.value) void onHostChange(true) })
</script>

<template>
  <div class="page" :class="{ embedded }">
    <div class="page-header">
      <div v-if="!embedded">
        <h2 class="page-title">{{ $t('文件管理') }}</h2>
      </div>
      <div class="header-actions">
        <el-select v-if="!embedded" :model-value="hostId" :placeholder="$t('请选择主机')" style="width: 180px" @change="selectHost">
          <el-option v-for="h in hosts" :key="h.id" :label="h.name" :value="h.id" />
        </el-select>
        <el-select v-model="credentialId" :placeholder="$t('默认凭据')" clearable style="width: 160px" @change="load">
          <el-option v-for="c in credentials" :key="c.id" :label="c.name" :value="c.id" />
        </el-select>
      </div>
    </div>

    <div class="panel">
      <div class="file-layout">
        <aside class="dir-nav">
          <div class="dir-nav-title">{{ $t('目录') }}</div>
          <div class="dir-crumbs">
            <button type="button" :title="$t('根目录')" @click="goRoot">/</button>
            <button
              v-for="seg in pathSegments"
              :key="seg.path"
              type="button"
              @click="openPath(seg.path)"
            >{{ seg.name }}</button>
          </div>
          <div class="dir-list">
            <button
              v-for="entry in dirEntries"
              :key="entry.path"
              type="button"
              class="dir-item"
              :title="entry.path"
              @click="enterDir(entry)"
            >
              <el-icon :size="13"><Folder /></el-icon>
              <span>{{ entry.name }}</span>
            </button>
            <div v-if="!dirEntries.length" class="dir-empty">{{ $t('无子目录') }}</div>
          </div>
        </aside>
        <div class="file-main">
          <div class="toolbar">
        <el-button :disabled="currentPath === '/'" @click="goParent"><el-icon><ArrowLeft /></el-icon>{{ $t('上级') }}</el-button>
        <el-button @click="goRoot"><el-icon><HomeFilled /></el-icon>{{ $t('根目录') }}</el-button>
        <el-input v-model="currentPath" style="width: 320px" @keyup.enter="load" />
        <el-button @click="load"><el-icon><Refresh /></el-icon>{{ $t('刷新') }}</el-button>
        <el-button v-if="canEdit" type="primary" @click="openMkdir"><el-icon><FolderAdd /></el-icon>{{ $t('新建目录') }}</el-button>
        <el-upload v-if="canEdit" :http-request="handleUpload" :show-file-list="false" accept="*">
          <el-button type="primary" plain><el-icon><Upload /></el-icon>{{ $t('上传文件') }}</el-button>
        </el-upload>
      </div>

      <el-table :data="listing.entries" v-loading="loading" style="width: 100%">
        <el-table-column :label="$t('名称')" min-width="260">
          <template #default="{ row }">
            <el-link type="primary" :underline="false" @click="isDir(row) && enterDir(row)">
              <el-icon style="vertical-align: middle; margin-right: 6px">
                <Folder v-if="isDir(row)" /><Document v-else />
              </el-icon>
              {{ row.name }}
            </el-link>
          </template>
        </el-table-column>
        <el-table-column :label="$t('类型')" width="100">
          <template #default="{ row }">{{ fileTypeText(row) }}</template>
        </el-table-column>
        <el-table-column :label="$t('大小')" width="120">
          <template #default="{ row }">{{ isDir(row) ? '-' : fmtSize(row.size) }}</template>
        </el-table-column>
        <el-table-column prop="permissions" :label="$t('权限')" width="120" />
        <el-table-column prop="owner" :label="$t('所有者')" width="120" />
        <el-table-column prop="modifiedAt" :label="$t('修改时间')" width="180" />
        <el-table-column :label="$t('操作')" width="220" fixed="right">
          <template #default="{ row }">
            <el-tooltip v-if="canEdit && !isDir(row) && row.size > 512 * 1024" :content="$t('文件超过 512KB，仅可下载查看')">
              <span><el-button link type="primary" disabled>{{ $t('编辑') }}</el-button></span>
            </el-tooltip>
            <el-button v-else-if="canEdit && !isDir(row)" link type="primary" @click="openEditor(row)">{{ $t('编辑') }}</el-button>
            <el-button link type="primary" @click="download(row)">{{ $t('下载') }}</el-button>
            <el-button v-if="canEdit" link type="warning" @click="openRename(row)">{{ $t('重命名') }}</el-button>
            <el-button v-if="canEdit" link type="danger" @click="remove(row)">{{ $t('删除') }}</el-button>
          </template>
        </el-table-column>
        <template #empty><div class="empty">{{ $t('该目录为空或未选择主机') }}</div></template>
      </el-table>
        </div>
      </div>
    </div>

    <el-dialog v-model="mkdirVisible" :title="$t('新建目录')" width="420px">
      <el-form label-position="top">
        <el-form-item :label="$t('目录名称')">
          <el-input v-model="mkdirForm.name" :placeholder="$t('例如：logs')" @keyup.enter="submitMkdir" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="mkdirVisible = false">{{ $t('取消') }}</el-button>
        <el-button type="primary" @click="submitMkdir">{{ $t('确定') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="renameVisible" :title="$t('重命名')" width="460px">
      <el-form label-position="top">
        <el-form-item :label="$t('新名称')">
          <el-input v-model="renameForm.name" @keyup.enter="submitRename" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="renameVisible = false">{{ $t('取消') }}</el-button>
        <el-button type="primary" @click="submitRename">{{ $t('确定') }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="editorVisible" :title="$t('编辑文件：{path}', { path: editorForm.path })" width="760px">
      <p v-if="editorForm.truncated" class="truncated-note">{{ $t('文件较大，内容未完整加载；为避免覆盖未读取内容，已禁用保存。') }}</p>
      <el-input v-model="editorForm.content" type="textarea" :rows="18" />
      <template #footer>
        <el-button @click="editorVisible = false">{{ $t('取消') }}</el-button>
        <el-button v-if="canEdit" type="primary" :disabled="editorForm.truncated" @click="saveEditor">{{ $t('保存') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page.embedded .page-header,
.page.embedded .header-actions,
.page.embedded .toolbar { flex-wrap: wrap; gap: var(--space-2); }
.page.embedded .toolbar :deep(.el-input) { width: 220px !important; }
.page.embedded .page-header { justify-content: flex-end; }
.panel { padding: var(--space-3); }
.page.embedded .panel { flex: 1; min-height: 0; display: flex; flex-direction: column; }
.toolbar { margin-bottom: var(--space-2); }
.truncated-note { margin: 0 0 var(--space-2); color: var(--warning); font-size: var(--fs-xs); }

.file-layout {
  display: flex;
  flex: 1;
  min-width: 0;
  min-height: 0;
  border: 0;
  border-radius: var(--radius-md);
  background: var(--surface-1);
  overflow: hidden;
}
.dir-nav {
  width: 180px;
  flex: none;
  display: flex;
  flex-direction: column;
  min-height: 0;
  border-right: 1px solid var(--border-light);
  background: var(--surface-2);
}
.dir-nav-title {
  height: 22px;
  flex: none;
  display: flex;
  align-items: center;
  padding: 0 var(--space-2);
  border-bottom: 1px solid var(--border-light);
  font-size: var(--fs-xs);
  color: var(--text-muted);
  letter-spacing: 0.5px;
}
.dir-crumbs {
  display: flex;
  flex-wrap: wrap;
  gap: 2px;
  padding: var(--space-2);
  border-bottom: 1px solid var(--border-light);
}
.dir-crumbs button {
  border: none;
  background: transparent;
  color: var(--text-muted);
  font: inherit;
  font-size: var(--fs-xs);
  cursor: pointer;
  padding: 2px 4px;
}
.dir-crumbs button:hover { color: var(--brand); background: var(--surface-3); }
.dir-list { flex: 1; min-height: 0; overflow: auto; padding: var(--space-1) 0; }
.dir-item {
  width: 100%;
  display: flex;
  align-items: center;
  gap: var(--space-2);
  padding: 4px var(--space-2);
  border: none;
  background: transparent;
  color: var(--text-regular);
  font: inherit;
  font-size: var(--fs-sm);
  cursor: pointer;
  text-align: left;
}
.dir-item:hover { background: var(--brand-soft); color: var(--brand); }
.dir-item span { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.dir-empty { padding: var(--space-3); font-size: var(--fs-xs); color: var(--text-faint); text-align: center; }
.file-main { flex: 1; min-width: 0; min-height: 0; display: flex; flex-direction: column; }
@media (max-width: 900px) {
  .file-layout { flex-direction: column; }
  .dir-nav { width: auto; border-right: none; border-bottom: 1px solid var(--border); }
  .dir-list { max-height: 96px; }
}
</style>
