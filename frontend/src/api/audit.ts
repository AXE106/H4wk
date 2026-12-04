import { http } from '@/utils/request'
import type { AuditLogView, PageResponse } from '@/types'

export const pageAuditLogs = (params: { username?: string; operation?: string; page?: number; size?: number }) =>
  http.get<PageResponse<AuditLogView>>('/audit-logs', params as Record<string, unknown>)
