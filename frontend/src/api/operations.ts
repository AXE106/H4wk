import service, { http, silent, TOKEN_KEY } from '@/utils/request'
import type {
  HostInfo, MetricSnapshot, MetricHistory, ProcessList,
  ServiceList, DirectoryListing, FileContent,
  FileOpResult, ModuleView, ModuleRunResult
} from '@/types'

export interface OpResult {
  success: boolean
  message: string
}

function qs(params: Record<string, string | number | boolean | undefined | null>): string {
  const parts: string[] = []
  for (const [k, v] of Object.entries(params)) {
    if (v !== undefined && v !== null && v !== '') {
      parts.push(`${k}=${encodeURIComponent(String(v))}`)
    }
  }
  return parts.length ? '?' + parts.join('&') : ''
}

export const monitorApi = {
  // info/collect 需要真实 SSH 连接：失败时静默，由调用方把主机标记为离线
  info: (hostId: number, credentialId: number | null) =>
    http.get<HostInfo>(`/monitor/${hostId}/info${qs({ credentialId })}`, undefined, silent),
  collect: (hostId: number, credentialId: number | null) =>
    http.post<MetricSnapshot>(`/monitor/${hostId}/collect${qs({ credentialId })}`, undefined, silent),
  history: (hostId: number, limit = 60) =>
    http.get<MetricHistory>(`/monitor/${hostId}/history${qs({ limit })}`)
}

export const processApi = {
  list: (hostId: number, credentialId: number | null, keyword?: string) =>
    http.get<ProcessList>(`/hosts/${hostId}/processes${qs({ credentialId, keyword })}`),
  terminate: (hostId: number, pid: number, credentialId: number | null, signal: string) =>
    http.delete<OpResult>(`/hosts/${hostId}/processes/${pid}${qs({ credentialId, signal })}`)
}

export const serviceApi = {
  list: (hostId: number, credentialId: number | null, all: boolean) =>
    http.get<ServiceList>(`/hosts/${hostId}/services${qs({ credentialId, all })}`),
  action: (hostId: number, name: string, credentialId: number | null, action: string) =>
    http.post<OpResult>(
      `/hosts/${hostId}/services/${encodeURIComponent(name)}/action${qs({ action, credentialId })}`)
}

export const fileApi = {
  list: (hostId: number, credentialId: number | null, path: string) =>
    http.get<DirectoryListing>(`/files/${hostId}/list${qs({ credentialId, path })}`),
  read: (hostId: number, credentialId: number | null, path: string) =>
    http.get<FileContent>(`/files/${hostId}/read${qs({ credentialId, path })}`),
  write: (hostId: number, credentialId: number | null, path: string, content: string) =>
    http.put<FileOpResult>(`/files/${hostId}/write${qs({ credentialId, path })}`, content),
  mkdir: (hostId: number, credentialId: number | null, path: string, name: string) =>
    http.post<FileOpResult>(`/files/${hostId}/mkdir${qs({ credentialId, path, name })}`),
  remove: (hostId: number, credentialId: number | null, path: string) =>
    http.delete<FileOpResult>(`/files/${hostId}${qs({ credentialId, path })}`),
  rename: (hostId: number, credentialId: number | null, from: string, to: string) =>
    http.post<FileOpResult>(`/files/${hostId}/rename${qs({ credentialId, from, to })}`),
  uploadUrl: (hostId: number, credentialId: number | null, path: string) =>
    `${service.defaults.baseURL}/files/${hostId}/upload${qs({ credentialId, path })}`,
  downloadUrl: (hostId: number, credentialId: number | null, path: string) =>
    `${service.defaults.baseURL}/files/${hostId}/download${qs({ credentialId, path })}`,
  tokenKey: TOKEN_KEY
}

export const moduleApi = {
  list: () => http.get<ModuleView[]>('/modules'),
  run: (code: string, hostId: number, credentialId: number | null, params: Record<string, string> = {}) =>
    http.post<ModuleRunResult>(
      `/modules/${code}/run${qs({ hostId, credentialId })}`, params)
}
