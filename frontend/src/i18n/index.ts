import { computed, ref } from 'vue'
import en from './en'

export type Locale = 'en' | 'zh-CN'

const STORAGE_KEY = 'hawk_ops_locale'

function readStoredLocale(): Locale {
  try {
    return localStorage.getItem(STORAGE_KEY) === 'zh-CN' ? 'zh-CN' : 'en'
  } catch {
    return 'en'
  }
}

export const locale = ref<Locale>(readStoredLocale())
export const isEnglish = computed(() => locale.value === 'en')

export function setLocale(next: Locale): void {
  locale.value = next
  try {
    localStorage.setItem(STORAGE_KEY, next)
  } catch {
    // ignore storage failures
  }
  if (typeof document !== 'undefined') {
    document.documentElement.lang = next === 'en' ? 'en' : 'zh-CN'
  }
}

export function toggleLocale(): void {
  setLocale(locale.value === 'en' ? 'zh-CN' : 'en')
}

function interpolate(text: string, params?: Record<string, string | number>): string {
  if (!params) return text
  return text.replace(/\{(\w+)\}/g, (match, key: string) => {
    const value = params[key]
    return value === undefined || value === null ? match : String(value)
  })
}

/** Translate a Chinese source string into the active language. */
export function t(key: string, params?: Record<string, string | number>): string {
  const text = locale.value === 'en' ? (en[key] ?? key) : key
  return interpolate(text, params)
}

/** Backend messages arrive in Chinese; map the common ones when English is active. */
export function localizeMessage(message?: string | null): string {
  if (!message) return ''
  if (locale.value !== 'en') return message
  return (en.backendMessages[message] ?? message) as string
}

/** Alert event messages are generated on the backend with Chinese fragments. */
export function localizeAlertMessage(message?: string | null): string {
  if (!message) return ''
  if (locale.value !== 'en') return message
  const replacements: Array<[string, string]> = [
    ['CPU 使用率', 'CPU usage'],
    ['内存使用率', 'Memory usage'],
    ['磁盘使用率', 'Disk usage'],
    ['系统负载', 'Load'],
    ['大于等于', '>='],
    ['小于等于', '<='],
    ['大于', '>'],
    ['小于', '<'],
    ['，当前', ', current']
  ]
  return replacements.reduce((text, [zh, en]) => text.split(zh).join(en), message)
}

export function useI18n() {
  return { locale, isEnglish, setLocale, toggleLocale, t, localizeMessage, localizeAlertMessage }
}

setLocale(locale.value)
