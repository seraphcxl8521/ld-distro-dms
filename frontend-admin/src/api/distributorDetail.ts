import type { EntityId } from './types'
import { tenantRequest } from './http'

/** 分销商状态（对齐 DistributorStatus） */
export type DistributorStatus = 'PENDING' | 'ACTIVE' | 'REJECTED' | 'FROZEN' | 'TERMINATED'

/** 等级变更类型（对齐 TierChangeType） */
export type TierChangeType = 'AUTO_UPGRADE' | 'MANUAL_ADJUST'

/** 状态徽章语义色（与 StatusBadge 一致） */
export type DistributorStatusTone = 'success' | 'warning' | 'error' | 'info' | 'neutral'

export const DISTRIBUTOR_STATUS_META: Record<DistributorStatus, { label: string; tone: DistributorStatusTone }> = {
  PENDING: { label: '待审核', tone: 'info' },
  ACTIVE: { label: '正常', tone: 'success' },
  REJECTED: { label: '已拒绝', tone: 'error' },
  FROZEN: { label: '已冻结', tone: 'warning' },
  TERMINATED: { label: '已清退', tone: 'neutral' },
}

/** 读取状态展示元数据，未知状态按中性展示 */
export function distributorStatusMeta(status: DistributorStatus | string): {
  label: string
  tone: DistributorStatusTone
} {
  return DISTRIBUTOR_STATUS_META[status as DistributorStatus] ?? { label: status || '未知', tone: 'neutral' }
}

/** 分销商详情（对齐 DistributorDetailView） */
export interface DistributorDetail {
  id: EntityId
  distributorNo: string
  inviteCode?: string | null
  mobileMasked: string
  nickname?: string | null
  parentId?: EntityId | null
  ancestorPath?: string | null
  depth?: number | null
  tierId?: EntityId | null
  tierLevel?: number | null
  status: DistributorStatus
  settledSalesAmount?: number | null
  settledOrderCount?: number | null
  directActiveCount?: number | null
  createdAt?: string | null
  updatedAt?: string | null
}

/** 下级子树节点（对齐 SubtreeNodeView） */
export interface SubtreeNode {
  id: EntityId
  distributorNo: string
  nickname?: string | null
  mobileMasked?: string | null
  parentId: EntityId
  depth: number
  tierId?: EntityId | null
  tierLevel: number
  status: DistributorStatus
  directActiveCount: number
}

/** 调级日志（对齐 TierChangeLogView） */
export interface TierChangeLog {
  id: EntityId
  distributorId: EntityId
  oldTierId?: EntityId | null
  newTierId?: EntityId | null
  changeType: TierChangeType
  triggerOrderId?: EntityId | null
  reason?: string | null
  operatorId?: EntityId | null
  createdAt?: string | null
}

/** 移线日志（对齐 ReparentLogView） */
export interface ReparentLog {
  id: EntityId
  distributorId: EntityId
  oldParentId?: EntityId | null
  newParentId?: EntityId | null
  oldAncestorPath?: string | null
  newAncestorPath?: string | null
  affectedSubtreeCount?: number | null
  reason?: string | null
  operatorId?: EntityId | null
  createdAt?: string | null
}

/** 明文手机号视图（对齐 PlainMobileView） */
export interface PlainMobileView {
  distributorId: EntityId
  mobile: string
}

/** 租户端：分销商详情 */
export function fetchDistributorDetail(id: EntityId): Promise<DistributorDetail> {
  return tenantRequest<DistributorDetail>({ url: `/distributors/${id}`, method: 'get' })
}

/** 租户端：下级子树（扁平节点列表，按 parentId 组装层级） */
export function fetchDistributorSubtree(id: EntityId, maxRelativeDepth?: number): Promise<SubtreeNode[]> {
  return tenantRequest<SubtreeNode[]>({
    url: `/distributors/${id}/subtree`,
    method: 'get',
    params: maxRelativeDepth === undefined ? undefined : { maxRelativeDepth },
  })
}

/** 租户端：调级日志 */
export function fetchDistributorTierLogs(id: EntityId): Promise<TierChangeLog[]> {
  return tenantRequest<TierChangeLog[]>({ url: `/distributors/${id}/tier-logs`, method: 'get' })
}

/** 租户端：移线日志 */
export function fetchDistributorReparentLogs(id: EntityId): Promise<ReparentLog[]> {
  return tenantRequest<ReparentLog[]>({ url: `/distributors/${id}/reparent-logs`, method: 'get' })
}

/** 租户端：按需查看明文手机号（后端写安全审计） */
export function fetchDistributorPlainMobile(id: EntityId): Promise<PlainMobileView> {
  return tenantRequest<PlainMobileView>({ url: `/distributors/${id}/plain-mobile`, method: 'get' })
}
