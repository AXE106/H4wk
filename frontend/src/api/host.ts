import { http } from '@/utils/request'
import type {
  CreateHostRequest,
  GroupView,
  HostView,
  PageResponse,
  UpdateHostRequest
} from '@/types'

export const pageHosts = (params: { keyword?: string; groupId?: number | null; status?: string; page?: number; size?: number }) =>
  http.get<PageResponse<HostView>>('/hosts', params as Record<string, unknown>)

export const createHost = (data: CreateHostRequest) => http.post<HostView>('/hosts', data)

export const createHostWithCredential = (data: { host: CreateHostRequest; credential: import('@/types').CreateCredentialRequest }) =>
  http.post<HostView>('/hosts/with-credential', data)

export const updateHost = (id: number, data: UpdateHostRequest) => http.put<HostView>(`/hosts/${id}`, data)

export const deleteHost = (id: number) => http.delete<void>(`/hosts/${id}`)

export const listGroups = () => http.get<GroupView[]>('/host-groups')

export const createGroup = (data: { name: string; description?: string; color?: string }) =>
  http.post<GroupView>('/host-groups', data)

export const updateGroup = (id: number, data: { name: string; description?: string; color?: string }) =>
  http.put<GroupView>(`/host-groups/${id}`, data)

export const deleteGroup = (id: number) => http.delete<void>(`/host-groups/${id}`)
