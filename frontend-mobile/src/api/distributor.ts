import { distributorRequest } from './http'

export interface DistributorProfile {
  distributorId: number
  nickname: string
  tierName: string
  status: string
}

export function fetchProfile() {
  return distributorRequest<DistributorProfile>({ url: '/profile' })
}
