import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { http, TOKEN_KEY } from '@/utils/request'
import type { LoginRequest, LoginResponse, UserInfo } from '@/types'

export const useUserStore = defineStore('user', () => {
  const token = ref<string>(localStorage.getItem(TOKEN_KEY) || '')
  const profile = ref<UserInfo | null>(null)
  const isLoggedIn = computed(() => token.value.length > 0)

  async function login(payload: LoginRequest): Promise<void> {
    const result = await http.post<LoginResponse>('/auth/login', payload)
    token.value = result.token
    profile.value = result.user
    localStorage.setItem(TOKEN_KEY, result.token)
  }

  async function loadProfile(): Promise<void> {
    if (!token.value) return
    try {
      profile.value = await http.get<UserInfo>('/auth/me')
    } catch (error) {
      // Token 失效 / 请求失败时清理本地状态，并向上抛出以便路由守卫重定向
      logoutLocal()
      throw error
    }
  }

  async function logout(): Promise<void> {
    try {
      if (token.value) await http.post<void>('/auth/logout')
    } catch {
      // Clear local state even if the sign-out API fails
    }
    logoutLocal()
  }

  function logoutLocal(): void {
    token.value = ''
    profile.value = null
    localStorage.removeItem(TOKEN_KEY)
  }

  function can(permission: string): boolean {
    if (!profile.value) return false
    return profile.value.roles.includes('ADMIN') || profile.value.permissions.includes(permission)
  }

  // Single capability used by the toolbar and command palette. Keeping this
  // rule here prevents subtly different quick-connect visibility conditions.
  const canQuickConnect = computed(() => can('ssh:connect') && (
    (can('host:edit') && can('credential:edit')) ||
    (can('host:view') && can('credential:view'))
  ))

  return { token, profile, isLoggedIn, login, logout, loadProfile, can, canQuickConnect }
})
