export {}

declare module 'vue' {
  interface ComponentCustomProperties {
    $t: (key: string, params?: Record<string, string | number>) => string
    $localizeMessage: (message?: string | null) => string
    $localizeAlertMessage: (message?: string | null) => string
  }
}
