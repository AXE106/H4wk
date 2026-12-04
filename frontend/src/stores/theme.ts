import { defineStore } from 'pinia'
import { computed, onScopeDispose, ref } from 'vue'

export type ThemeMode = 'dark' | 'light'

/** Appearance follows the operating system. There is intentionally no in-app theme switch. */
export const useThemeStore = defineStore('theme', () => {
  const media = typeof window !== 'undefined' ? window.matchMedia('(prefers-color-scheme: dark)') : null
  const mode = ref<ThemeMode>(media?.matches ? 'dark' : 'light')

  function apply(): void {
    document.documentElement.classList.toggle('dark', mode.value === 'dark')
    document.documentElement.dataset.theme = mode.value
  }

  function onSystemChange(event: MediaQueryListEvent): void {
    mode.value = event.matches ? 'dark' : 'light'
    apply()
  }

  media?.addEventListener('change', onSystemChange)
  apply()
  onScopeDispose(() => media?.removeEventListener('change', onSystemChange))

  // Compatibility for any legacy, currently unmounted toolbar component.
  function setMode(_next: ThemeMode): void { apply() }
  function toggle(): void { apply() }

  return { mode: computed(() => mode.value), apply, setMode, toggle }
})
