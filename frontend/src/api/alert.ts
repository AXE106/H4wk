import { http } from '@/utils/request'
import type {
  AlertEventView,
  AlertRuleRequest,
  AlertRuleView,
  AlertSummary,
  PageResponse
} from '@/types'

export interface AlertEventParams {
  status?: string
  level?: string
  keyword?: string
  page: number
  size: number
}

export const alertApi = {
  summary: () => http.get<AlertSummary>('/alerts/summary'),
  listRules: () => http.get<AlertRuleView[]>('/alerts/rules'),
  createRule: (payload: AlertRuleRequest) => http.post<AlertRuleView>('/alerts/rules', payload),
  updateRule: (id: number, payload: AlertRuleRequest) =>
    http.put<AlertRuleView>(`/alerts/rules/${id}`, payload),
  removeRule: (id: number) => http.delete<void>(`/alerts/rules/${id}`),
  listEvents: (params: AlertEventParams) => http.get<PageResponse<AlertEventView>>('/alerts/events', params),
  acknowledge: (id: number) => http.post<AlertEventView>(`/alerts/events/${id}/ack`),
  resolve: (id: number) => http.post<AlertEventView>(`/alerts/events/${id}/resolve`)
}
