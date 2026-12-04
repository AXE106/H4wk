import { http } from '@/utils/request'
import type { ConnectionTestResult } from '@/types'

export interface SshProbeRequest {
  name?: string
  hostname: string
  port: number
  username: string
  authType: 'PASSWORD' | 'KEY'
  secret: string
  passphrase?: string
}

/** Probe a connection with unsaved credentials. Persists nothing. */
export const probeSsh = (data: SshProbeRequest) =>
  http.post<ConnectionTestResult>('/ssh/probe', data)
