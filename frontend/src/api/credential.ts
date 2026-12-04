import { http } from '@/utils/request'
import type { ConnectionTestResult, CreateCredentialRequest, CredentialView, UpdateCredentialRequest } from '@/types'

const base = (hostId: number) => `/hosts/${hostId}/credentials`

export const listCredentials = (hostId: number) =>
  http.get<CredentialView[]>(base(hostId))

export const createCredential = (hostId: number, data: CreateCredentialRequest) =>
  http.post<CredentialView>(base(hostId), data)

export const updateCredential = (hostId: number, id: number, data: UpdateCredentialRequest) =>
  http.put<CredentialView>(`${base(hostId)}/${id}`, data)

export const deleteCredential = (hostId: number, id: number) =>
  http.delete<void>(`${base(hostId)}/${id}`)

export const testCredential = (hostId: number, id: number) =>
  http.post<ConnectionTestResult>(`${base(hostId)}/${id}/test`)
