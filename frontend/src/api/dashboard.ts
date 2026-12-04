import { http } from '@/utils/request'
import type { DashboardStats } from '@/types'

export const getDashboardStats = () => http.get<DashboardStats>('/dashboard/stats')
