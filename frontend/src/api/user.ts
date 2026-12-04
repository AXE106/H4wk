import { http } from '@/utils/request'
import type {
  CreateUserRequest,
  PageResponse,
  RoleView,
  UpdateUserRequest,
  UserView
} from '@/types'

export const pageUsers = (params: { keyword?: string; page?: number; size?: number }) =>
  http.get<PageResponse<UserView>>('/users', params as Record<string, unknown>)

export const listRoles = () => http.get<RoleView[]>('/users/roles')

export const createUser = (data: CreateUserRequest) => http.post<UserView>('/users', data)

export const updateUser = (id: number, data: UpdateUserRequest) => http.put<UserView>(`/users/${id}`, data)

export const deleteUser = (id: number) => http.delete<void>(`/users/${id}`)
