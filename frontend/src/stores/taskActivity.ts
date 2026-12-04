import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { taskApi } from '@/api/task'
import { useUserStore } from '@/stores/user'
import type { TaskView } from '@/types'

/**
 * Shared lightweight task activity cache for the toolbar and Inspector.
 * The toolbar owns the polling lifetime; consumers share the same in-flight
 * refresh and never start their own copy of the same polling loop.
 */
export const useTaskActivityStore = defineStore('taskActivity', () => {
  const userStore = useUserStore()
  const recentTasks = ref<TaskView[]>([])
  const runningTasks = ref<TaskView[]>([])
  const runningCount = ref(0)
  const loading = ref(false)

  let pending: Promise<void> | null = null
  let subscribers = 0
  let timer: number | undefined

  async function refresh(): Promise<void> {
    if (!userStore.can('task:view')) {
      recentTasks.value = []
      runningTasks.value = []
      runningCount.value = 0
      return
    }
    if (pending) return pending

    loading.value = true
    pending = (async () => {
      const [recentPage, runningPage] = await Promise.all([
        taskApi.list({ page: 0, size: 20 }).catch(() => null),
        taskApi.list({ status: 'RUNNING', page: 0, size: 10 }).catch(() => null)
      ])
      if (recentPage) recentTasks.value = recentPage.content
      if (runningPage) {
        runningTasks.value = runningPage.content.filter(task => String(task.status).toUpperCase() === 'RUNNING')
        runningCount.value = runningPage.total ?? runningTasks.value.length
      }
    })().finally(() => {
      loading.value = false
      pending = null
    })
    return pending
  }

  function startPolling(intervalMs = 15000): () => void {
    subscribers += 1
    if (subscribers === 1) {
      void refresh()
      timer = window.setInterval(() => void refresh(), intervalMs)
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

  const hasRunningTasks = computed(() => runningCount.value > 0)

  return { recentTasks, runningTasks, runningCount, loading, hasRunningTasks, refresh, startPolling }
})
