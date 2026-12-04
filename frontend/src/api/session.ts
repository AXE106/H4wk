import { http } from '@/utils/request'
import type { CreateSessionRequest, PageResponse, SessionView } from '@/types'

export const listActiveSessions = () =>
  http.get<SessionView[]>('/sessions/active')

export const listSessionHistory = (params: { status?: string; page?: number; size?: number }) =>
  http.get<PageResponse<SessionView>>('/sessions/history', params as Record<string, unknown>)

export const createSession = (data: CreateSessionRequest) =>
  http.post<SessionView>('/sessions', data)

export const reconnectSession = (uuid: string) =>
  http.post<SessionView>(`/sessions/${uuid}/reconnect`)

export const closeSession = (uuid: string) =>
  http.delete<void>(`/sessions/${uuid}`)
