import { tenantRequest } from './http'
import type { PageQuery, PageResult, EntityId } from './types'

/** 分销商状态（对齐 DistributorStatus） */
export type DistributorStatus = 'PENDING' | 'ACTIVE' | 'REJECTED' | 'FROZEN' | 'TERMINATED'

/** 徽章语义色 */
export type DistributorStatusTone = 'success' | 'warning' | 'error' | 'info' | 'neutral'

/** 分销商状态展示文案与语义色 */
export const DISTRIBUTOR_STATUS_META: Record<DistributorStatus, { label: string; tone: DistributorStatusTone }> = {
  PENDING: { label: '待审核', tone: 'warning' },
  ACTIVE: { label: '正常', tone: 'success' },
  REJECTED: { label: '已拒绝', tone: 'error' },
  FROZEN: { label: '已冻结', tone: 'warning' },
  TERMINATED: { label: '已清退', tone: 'neutral' },
}

/** 分销商治理操作类型 */
export type DistributorActionType =
  | 'approve'
  | 'reject'
  | 'freeze'
  | 'unfreeze'
  | 'adjustTier'
  | 'resetPassword'
  | 'reparent'
  | 'terminate'

/** 分销商列表行视图（对齐 DistributorSummaryView，仅含脱敏手机号） */
export interface DistributorSummaryView {
  id: EntityId
  distributorNo: string
  inviteCode: string
  mobileMasked: string
  nickname: string | null
  parentId: EntityId
  depth: number
  tierId: EntityId | null
  tierLevel: number
  status: DistributorStatus
  directActiveCount: number
  createdAt: string
}

/** 分销商详情视图（对齐 DistributorDetailView，仅含脱敏手机号） */
export interface DistributorDetailView {
  id: EntityId
  distributorNo: string
  inviteCode: string
  mobileMasked: string
  nickname: string | null
  parentId: EntityId
  ancestorPath: string
  depth: number
  tierId: EntityId | null
  tierLevel: number
  status: DistributorStatus
  settledSalesAmount: number
  settledOrderCount: number
  directActiveCount: number
  createdAt: string
  updatedAt: string
}

/** 明文手机号查看结果（对齐 PlainMobileView） */
export interface PlainMobileView {
  distributorId: EntityId
  mobile: string
}

/** 分销商等级视图（对齐 TierView） */
export interface TierView {
  id: EntityId
  tierCode: string
  tierName: string
  tierLevel: number
  upgradeRule: unknown
  createdAt: string
  updatedAt: string
}

/** 分销商分页查询参数（对齐 TenantDistributorController#listDistributors） */
export interface DistributorPageQuery extends PageQuery {
  status?: DistributorStatus
  tierId?: EntityId
  distributorNo?: string
  inviteCode?: string
  mobile?: string
  keyword?: string
}

/** 人工创建分销商参数（对齐 CreateDistributorRequest） */
export interface CreateDistributorParams {
  mobile: string
  password: string
  nickname?: string
  parentId?: EntityId
  tierId?: EntityId
}

/** 驳回入驻参数（对齐 RejectDistributorRequest） */
export interface RejectDistributorParams {
  reason: string
}

/** 冻结/解冻参数（对齐 Freeze/UnfreezeDistributorRequest） */
export interface StatusReasonParams {
  reason?: string
}

/** 人工调级参数（对齐 AdjustTierRequest） */
export interface AdjustTierParams {
  targetTierId: EntityId
  reason?: string
}

/** 重置分销商密码参数（对齐 ResetDistributorPasswordRequest） */
export interface ResetDistributorPasswordParams {
  newPassword: string
}

/** 移线参数（对齐 ReparentDistributorRequest） */
export interface ReparentDistributorParams {
  newParentId: EntityId
  reason?: string
}

/** 清退参数（对齐 TerminateDistributorRequest） */
export interface TerminateDistributorParams {
  reason?: string
  forceClearanceConfirmed: boolean
}

/** 移线结果（对齐 ReparentResultView） */
export interface ReparentResultView {
  distributorId: EntityId
  oldParentId: EntityId
  newParentId: EntityId
  oldAncestorPath: string
  newAncestorPath: string
  affectedSubtreeCount: number
}

/** 清退结果（对齐 TerminateResultView） */
export interface TerminateResultView {
  distributorId: EntityId
  promotedChildCount: number
  promotedToParentId: EntityId
}

/** 分销商树查询参数（不分页，对齐 TenantDistributorController#listDistributorTree） */
export type DistributorTreeQuery = Omit<DistributorPageQuery, 'pageNo' | 'pageSize'>

/** 租户端：分页查询分销商 */
export function listDistributors(params: DistributorPageQuery): Promise<PageResult<DistributorSummaryView>> {
  return tenantRequest<PageResult<DistributorSummaryView>>({ url: '/distributors', method: 'get', params })
}

/** 租户端：查询全量分销商扁平列表（前端按 parentId 组装树，筛选时后端补齐祖先节点） */
export function listDistributorTree(
  params: DistributorTreeQuery = {},
): Promise<DistributorSummaryView[]> {
  return tenantRequest<DistributorSummaryView[]>({ url: '/distributors/tree', method: 'get', params })
}

/** 租户端：查询分销商详情（详情钩子基础接口） */
export function getDistributor(id: EntityId): Promise<DistributorDetailView> {
  return tenantRequest<DistributorDetailView>({ url: `/distributors/${id}`, method: 'get' })
}

/** 租户端：按需查看明文手机号（需 pii:decrypt，后端写审计日志） */
export function revealDistributorPlainMobile(id: EntityId): Promise<PlainMobileView> {
  return tenantRequest<PlainMobileView>({ url: `/distributors/${id}/plain-mobile`, method: 'get' })
}

/** 租户端：人工创建分销商 */
export function createDistributor(data: CreateDistributorParams): Promise<DistributorDetailView> {
  return tenantRequest<DistributorDetailView>({ url: '/distributors', method: 'post', data })
}

/** 租户端：审核通过 */
export function approveDistributor(id: EntityId): Promise<DistributorDetailView> {
  return tenantRequest<DistributorDetailView>({ url: `/distributors/${id}/approve`, method: 'post' })
}

/** 租户端：驳回入驻申请 */
export function rejectDistributor(id: EntityId, data: RejectDistributorParams): Promise<DistributorDetailView> {
  return tenantRequest<DistributorDetailView>({ url: `/distributors/${id}/reject`, method: 'post', data })
}

/** 租户端：冻结分销商 */
export function freezeDistributor(id: EntityId, data: StatusReasonParams): Promise<DistributorDetailView> {
  return tenantRequest<DistributorDetailView>({ url: `/distributors/${id}/freeze`, method: 'post', data })
}

/** 租户端：解冻分销商 */
export function unfreezeDistributor(id: EntityId, data: StatusReasonParams): Promise<DistributorDetailView> {
  return tenantRequest<DistributorDetailView>({ url: `/distributors/${id}/unfreeze`, method: 'post', data })
}

/** 租户端：人工调级 */
export function adjustDistributorTier(id: EntityId, data: AdjustTierParams): Promise<DistributorDetailView> {
  return tenantRequest<DistributorDetailView>({ url: `/distributors/${id}/tier`, method: 'post', data })
}

/** 租户端：重置分销商登录密码 */
export function resetDistributorPassword(id: EntityId, data: ResetDistributorPasswordParams): Promise<void> {
  return tenantRequest<void>({ url: `/distributors/${id}/reset-password`, method: 'post', data })
}

/** 租户端：分销商移线 */
export function reparentDistributor(id: EntityId, data: ReparentDistributorParams): Promise<ReparentResultView> {
  return tenantRequest<ReparentResultView>({ url: `/distributors/${id}/reparent`, method: 'post', data })
}

/** 租户端：清退分销商 */
export function terminateDistributor(id: EntityId, data: TerminateDistributorParams): Promise<TerminateResultView> {
  return tenantRequest<TerminateResultView>({ url: `/distributors/${id}/terminate`, method: 'post', data })
}

/** 租户端：分销商等级下拉数据（复用 TenantTierController#listTiers） */
export function listDistributorTiers(): Promise<TierView[]> {
  return tenantRequest<TierView[]>({ url: '/tiers', method: 'get' })
}
