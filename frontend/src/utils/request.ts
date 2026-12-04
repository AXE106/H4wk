import axios, { type AxiosInstance, type AxiosRequestConfig, type InternalAxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'
import type { ApiResponse } from '@/types'
import { localizeMessage } from '@/i18n'

// 扩展 axios 请求配置，支持「静默错误」标记
declare module 'axios' {
  interface AxiosRequestConfig {
    silentError?: boolean
  }
}

const TOKEN_KEY = 'ops_token'

const service: AxiosInstance = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || '/api',
  timeout: 15000
})

service.interceptors.request.use((config: InternalAxiosRequestConfig) => {
  const token = localStorage.getItem(TOKEN_KEY)
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

function handleUnauthorized(): void {
  localStorage.removeItem(TOKEN_KEY)
  if (window.location.pathname !== '/login') {
    window.location.href = '/login'
  }
}

/** 静默请求：失败时不弹全局提示（用于心跳/监控探测等后台采集） */
export const silent: AxiosRequestConfig = { silentError: true }

service.interceptors.response.use(
  (response) => {
    const body = response.data as ApiResponse<unknown>
    if (body && typeof body === 'object' && 'code' in body && body.code !== 200) {
      if (body.code === 401) handleUnauthorized()
      if (!response.config.silentError) {
        ElMessage.error(localizeMessage(body.message || '请求失败'))
      }
      return Promise.reject(new Error(localizeMessage(body.message || '请求失败')))
    }
    return response
  },
  (error) => {
    const status = error.response?.status
    const isSilent = Boolean(error.config?.silentError)
    if (status === 401) {
      handleUnauthorized()
      if (!isSilent) ElMessage.error(localizeMessage('登录状态已过期，请重新登录'))
    } else if (status === 403) {
      if (!isSilent) ElMessage.error(localizeMessage('没有权限执行该操作'))
    } else if (!isSilent) {
      ElMessage.error(localizeMessage(error.response?.data?.message || error.message || '网络异常'))
    }
    return Promise.reject(error)
  }
)

export const http = {
  get<T>(url: string, params?: object, config?: AxiosRequestConfig): Promise<T> {
    return service.get<ApiResponse<T>>(url, { ...config, params }).then((res) => res.data.data)
  },
  post<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T> {
    return service.post<ApiResponse<T>>(url, data, config).then((res) => res.data.data)
  },
  put<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T> {
    return service.put<ApiResponse<T>>(url, data, config).then((res) => res.data.data)
  },
  delete<T = void>(url: string, config?: AxiosRequestConfig): Promise<T> {
    return service.delete<ApiResponse<T>>(url, config).then((res) => res.data.data)
  }
}

export { TOKEN_KEY }
export default service
