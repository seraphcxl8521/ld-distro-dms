import { platformRequest } from './http'

export interface TenantSummary {
  id: number
  tenantCode: string
  tenantName: string
  status: 'ACTIVE' | 'SUSPENDED'
}

export function fetchTenants() {
  return platformRequest<TenantSummary[]>({ url: '/tenants', method: 'get' })
}
