import { onBeforeUnmount, ref, watch, type Ref } from 'vue'
import * as echarts from 'echarts'
import { useThemeStore } from '@/stores/theme'

export interface ChartPalette {
  isDark: boolean
  text: string
  muted: string
  border: string
  split: string
  surface: string
  brand: string
  success: string
  warning: string
  danger: string
  purple: string
}

function readPalette(): ChartPalette {
  const style = getComputedStyle(document.documentElement)
  const token = (name: string, fallback: string): string =>
    style.getPropertyValue(name).trim() || fallback
  return {
    isDark: document.documentElement.classList.contains('dark'),
    text: token('--text-regular', '#c5ccd5'),
    muted: token('--text-muted', '#8f99a5'),
    border: token('--border', '#363d47'),
    split: token('--border-light', '#2c323a'),
    surface: token('--surface-1', '#1e2229'),
    brand: token('--brand', '#6b9bd1'),
    success: token('--success', '#4f9d72'),
    warning: token('--warning', '#b38a4c'),
    danger: token('--danger', '#c46363'),
    purple: token('--purple', '#8d7bb5')
  }
}

type EventHandler = (params: unknown) => void

/**
 * ECharts 主题感知封装：
 * - 监听主题切换重建实例、监听容器尺寸变化自动 resize
 * - 检测容器 DOM 被 v-if 卸载重建后重新 init，避免向已销毁实例 setOption（切换主机图表空白）
 * - 事件绑定在实例重建后自动恢复
 * 图表颜色统一取自 CSS 设计令牌。
 */
export function useEChart(
  el: Ref<HTMLElement | null>,
  optionFactory: (palette: ChartPalette) => echarts.EChartsOption
) {
  const theme = useThemeStore()
  const chart = ref<echarts.ECharts | null>(null)
  let observer: ResizeObserver | null = null
  /** 当前实例绑定的 DOM 节点，用于检测 v-if 重建 */
  let boundEl: HTMLElement | null = null
  /** 待绑定的事件，实例重建后重放 */
  const eventHandlers = new Map<string, EventHandler>()

  function initChart(target: HTMLElement): void {
    chart.value = echarts.init(target, theme.mode === 'dark' ? 'dark' : undefined)
    boundEl = target
    for (const [event, handler] of eventHandlers) {
      chart.value.on(event, handler)
    }
    if (typeof ResizeObserver !== 'undefined') {
      observer = new ResizeObserver(() => chart.value?.resize())
      observer.observe(target)
    }
  }

  function disposeChart(): void {
    observer?.disconnect()
    observer = null
    chart.value?.dispose()
    chart.value = null
    boundEl = null
  }

  function render(): void {
    if (!el.value) return
    // DOM 被替换（v-if/v-for 重建）时，旧实例已失效，必须先销毁再重建
    if (chart.value && boundEl !== el.value) {
      disposeChart()
    }
    if (!chart.value) {
      initChart(el.value)
    }
    const instance = chart.value
    if (!instance) return
    instance.setOption(optionFactory(readPalette()), true)
    instance.resize()
  }

  /** 绑定 ECharts 事件；实例重建后自动恢复绑定 */
  function on(event: string, handler: EventHandler): void {
    eventHandlers.set(event, handler)
    chart.value?.on(event, handler)
  }

  watch(() => theme.mode, () => {
    disposeChart()
    void Promise.resolve().then(render)
  })

  onBeforeUnmount(() => {
    eventHandlers.clear()
    disposeChart()
  })

  return { chart, render, on, dispose: disposeChart }
}
