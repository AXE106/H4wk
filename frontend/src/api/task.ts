import { http } from '@/utils/request'
import type {
  BatchProgress, BatchSubmitRequest, BatchSubmitResponse,
  PageResponse, TaskDetail, TaskView
} from '@/types'

export interface TaskListParams {
  status?: string
  moduleCode?: string
  keyword?: string
  page: number
  size: number
}

export const taskApi = {
  submit: (payload: BatchSubmitRequest) => http.post<BatchSubmitResponse>('/tasks/batch', payload),
  list: (params: TaskListParams) => http.get<PageResponse<TaskView>>('/tasks', params),
  detail: (id: number) => http.get<TaskDetail>(`/tasks/${id}`),
  progress: (batchId: string) => http.get<BatchProgress>(`/tasks/batch/${batchId}/progress`),
  cancel: (id: number) => http.post<void>(`/tasks/${id}/cancel`),
  remove: (id: number) => http.delete<void>(`/tasks/${id}`)
}
