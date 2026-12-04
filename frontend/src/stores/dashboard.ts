import { defineStore } from 'pinia'
import { ref } from 'vue'
import { getDashboardStats } from '@/api/dashboard'
import type { DashboardStats } from '@/types'

/** 共享仪表盘统计：布局徽标与仪表盘页面同时需要，避免重复请求与竞态。 */
export const useDashboardStore = defineStore('dashboard', () => {
  const stats = ref<DashboardStats | null>(null)
  const loading = ref(false)
  let pending: Promise<DashboardStats> | null = null

  async function load(force = false): Promise<DashboardStats> {
    if (!force && stats.value) return stats.value
    if (pending) return pending
    loading.value = true
    pending = getDashboardStats()
      .then((value) => {
        stats.value = value
        return value
      })
      .finally(() => {
        loading.value = false
        pending = null
      })
    return pending
  }

  function invalidate(): void {
    stats.value = null
  }

  return { stats, loading, load, invalidate }
})
