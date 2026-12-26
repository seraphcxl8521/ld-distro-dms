import { tenantRequest } from './http'

export interface DashboardOverview {
  distributorCount: number
  orderCount: number
  pendingWithdrawalCount: number
}

export function fetchDashboardOverview() {
  return tenantRequest<DashboardOverview>({ url: '/dashboard/overview', method: 'get' })
}
