import { defineStore } from 'pinia'
import { ref } from 'vue'
import { alertApi } from '@/api/alert'
import { useUserStore } from '@/stores/user'
import type { AlertSummary } from '@/types'

/** 顶部通知与告警页共享汇总数据，避免重复轮询与竞态。 */
export const useAlertStore = defineStore('alert', () => {
  const userStore = useUserStore()
  const summary = ref<AlertSummary | null>(null)
  const loading = ref(false)
  let pending: Promise<AlertSummary> | null = null
  let subscribers = 0
  let timer: number | undefined

  async function load(force = false): Promise<AlertSummary> {
    if (!force && summary.value) return summary.value
    if (pending) return pending
    loading.value = true
    pending = alertApi.summary()
      .then((value) => {
        summary.value = value
        return value
      })
      .finally(() => {
        loading.value = false
        pending = null
      })
    return pending
  }

  function invalidate(): void {
    summary.value = null
  }

  /** Share one summary refresh loop between the Inspector and Alert Center. */
  function startPolling(intervalMs = 15000): () => void {
    subscribers += 1
    if (subscribers === 1 && userStore.can('alert:view')) {
      void load(true).catch(() => undefined)
      timer = window.setInterval(() => {
        if (userStore.can('alert:view')) void load(true).catch(() => undefined)
      }, intervalMs)
    }

    let stopped = false
    return () => {
      if (stopped) return
      stopped = true
      subscribers = Math.max(0, subscribers - 1)
      if (subscribers === 0 && timer !== undefined) {
        window.clearInterval(timer)
        timer = undefined
      }
    }
  }

  return { summary, loading, load, invalidate, startPolling }
})
