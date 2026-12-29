import type { EntityId } from './types'
import { tenantRequest } from './http'

/** 晋升条件匹配模式：ALL=全部满足，ANY=任一满足 */
export type UpgradeMatchMode = 'ALL' | 'ANY'

/** 分销商等级晋升规则（对齐 UpgradeRule） */
export interface UpgradeRule {
  matchMode: UpgradeMatchMode
  /** 最低已结算销售金额（分）；空或 <= 0 视为不限制 */
  minSettledSalesAmount: number | null
  /** 最低已结算订单数；空或 <= 0 视为不限制 */
  minSettledOrderCount: number | null
  /** 最低直属活跃分销商数；空或 <= 0 视为不限制 */
  minDirectActiveCount: number | null
}

/** 分销商等级视图（对齐 TierView） */
export interface TierView {
  id: EntityId
  tierCode: string
  tierName: string
  tierLevel: number
  upgradeRule: UpgradeRule
  createdAt: string
  updatedAt: string
}

/** 新建/更新分销商等级请求（对齐 CreateTierRequest / UpdateTierRequest） */
export interface TierSaveParams {
  tierCode: string
  tierName: string
  tierLevel: number
  /** 晋升规则 JSON 文本，可为空表示不限制 */
  upgradeRule: string
}

/** 租户端：分销商等级列表 */
export function listTiers(): Promise<TierView[]> {
  return tenantRequest<TierView[]>({ url: '/tiers', method: 'get' })
}

/** 租户端：分销商等级详情 */
export function getTier(id: EntityId): Promise<TierView> {
  return tenantRequest<TierView>({ url: `/tiers/${id}`, method: 'get' })
}

/** 租户端：新建分销商等级 */
export function createTier(params: TierSaveParams): Promise<TierView> {
  return tenantRequest<TierView>({ url: '/tiers', method: 'post', data: params })
}

/** 租户端：更新分销商等级 */
export function updateTier(id: EntityId, params: TierSaveParams): Promise<TierView> {
  return tenantRequest<TierView>({ url: `/tiers/${id}`, method: 'put', data: params })
}

/** 租户端：删除分销商等级 */
export function deleteTier(id: EntityId): Promise<void> {
  return tenantRequest<void>({ url: `/tiers/${id}`, method: 'delete' })
}
