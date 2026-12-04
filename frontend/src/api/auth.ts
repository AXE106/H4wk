import { http } from '@/utils/request'
import type { LoginRequest, LoginResponse, UserInfo } from '@/types'

export const login = (data: LoginRequest) => http.post<LoginResponse>('/auth/login', data)
export const getMe = () => http.get<UserInfo>('/auth/me')
export const logout = () => http.post<void>('/auth/logout')
export const changePassword = (oldPassword: string, newPassword: string) =>
  http.post<void>('/auth/change-password', { oldPassword, newPassword })
