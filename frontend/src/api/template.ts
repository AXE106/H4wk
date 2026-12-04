import { http } from '@/utils/request'
import type { BatchSubmitResponse, TaskTemplateRequest, TaskTemplateView } from '@/types'

export const templateApi = {
  list: () => http.get<TaskTemplateView[]>('/task-templates'),
  create: (payload: TaskTemplateRequest) => http.post<TaskTemplateView>('/task-templates', payload),
  update: (id: number, payload: TaskTemplateRequest) =>
    http.put<TaskTemplateView>(`/task-templates/${id}`, payload),
  remove: (id: number) => http.delete<void>(`/task-templates/${id}`),
  run: (id: number) => http.post<BatchSubmitResponse>(`/task-templates/${id}/run`)
}
