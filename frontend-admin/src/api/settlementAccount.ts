import { tenantRequest } from './http'
import type { PageQuery, PageResult, SortQuery, TimeRangeQuery, EntityId } from './types'

/** 结算账户状态：NORMAL 正常，FROZEN 已止付 */
export type SettlementAccountStatus = 'NORMAL' | 'FROZEN'

/** 资金流水业务类型（对齐 LedgerBizType） */
export type LedgerBizType =
  | 'COMM_FREEZE'
  | 'COMM_SETTLE'
  | 'ARREARS_OFFSET'
  | 'REV_DEDUCT_FROZEN'
  | 'REV_DEDUCT_WITHDRAWABLE'
  | 'REV_TO_ARREARS'
  | 'WITHDRAW_FREEZE'
  | 'WITHDRAW_SUCCESS'
  | 'WITHDRAW_REFUND'
  | 'MANUAL_CLEARANCE'

/** 资金桶（对齐 SettlementBucket） */
export type SettlementBucket = 'FROZEN' | 'WITHDRAWABLE' | 'PENDING_WITHDRAW' | 'ARREARS'

/** 结算账户只读视图（对齐 SettlementAccountView，金额为整型分） */
export interface SettlementAccountView {
  accountId: EntityId
  tenantId: EntityId
  distributorId: EntityId
  frozenAmount: number
  withdrawableAmount: number
  pendingWithdrawAmount: number
  arrearsAmount: number
  status: SettlementAccountStatus
  updatedAt: string
}

/** 结算账户四桶快照（对齐 SettlementAccountSnapshot） */
export interface SettlementAccountSnapshot {
  tenantId: EntityId
  distributorId: EntityId
  frozenAmount: number
  withdrawableAmount: number
  pendingWithdrawAmount: number
  arrearsAmount: number
  status: SettlementAccountStatus
}

/** 人工核销结果（对齐 ManualClearanceResult） */
export interface ManualClearanceResult {
  tenantId: EntityId
  distributorId: EntityId
  clearedFrozenAmount: number
  clearedWithdrawableAmount: number
  clearedArrearsAmount: number
  accountSnapshot: SettlementAccountSnapshot
}

/** 资金流水只读视图（对齐 LedgerEntryView，金额为整型分） */
export interface LedgerEntryView {
  id: EntityId
  accountId: EntityId
  distributorId: EntityId
  bizType: LedgerBizType
  bizNo: string
  bucket: SettlementBucket
  deltaAmount: number
  balanceBefore: number
  balanceAfter: number
  createdAt: string
}

/** 租户端结算账户列表查询参数 */
export interface SettlementAccountListQuery extends PageQuery {
  distributorId?: EntityId
  status?: SettlementAccountStatus
  hasArrears?: boolean
}

/** 租户端资金流水列表查询参数 */
export interface SettlementLedgerListQuery extends PageQuery, SortQuery, TimeRangeQuery {
  distributorId?: EntityId
  bizType?: LedgerBizType
  bucket?: SettlementBucket
  bizNo?: string
}

/** 账户止付 / 解除止付 / 人工核销请求体（强制 reason，由 DangerConfirmModal 保证非空） */
export interface SettlementReasonRequest {
  reason: string
}

/** 租户端：分页查询结算账户 */
export function listSettlementAccounts(
  params: SettlementAccountListQuery = {},
): Promise<PageResult<SettlementAccountView>> {
  return tenantRequest<PageResult<SettlementAccountView>>({
    url: '/settlement/accounts',
    method: 'get',
    params,
  })
}

/** 租户端：结算账户详情 */
export function getSettlementAccount(distributorId: EntityId): Promise<SettlementAccountView> {
  return tenantRequest<SettlementAccountView>({
    url: `/settlement/accounts/${distributorId}`,
    method: 'get',
  })
}

/** 租户端：账户止付（需 withdrawal:approve） */
export function freezeSettlementAccount(
  distributorId: EntityId,
  data: SettlementReasonRequest,
): Promise<SettlementAccountSnapshot> {
  return tenantRequest<SettlementAccountSnapshot>({
    url: `/settlement/accounts/${distributorId}/freeze`,
    method: 'post',
    data,
  })
}

/** 租户端：解除账户止付（需 withdrawal:approve） */
export function unfreezeSettlementAccount(
  distributorId: EntityId,
  data: SettlementReasonRequest,
): Promise<SettlementAccountSnapshot> {
  return tenantRequest<SettlementAccountSnapshot>({
    url: `/settlement/accounts/${distributorId}/unfreeze`,
    method: 'post',
    data,
  })
}

/** 租户端：人工核销（不可逆，需 withdrawal:approve） */
export function manualClearanceSettlementAccount(
  distributorId: EntityId,
  data: SettlementReasonRequest,
): Promise<ManualClearanceResult> {
  return tenantRequest<ManualClearanceResult>({
    url: `/settlement/accounts/${distributorId}/manual-clearance`,
    method: 'post',
    data,
  })
}

/** 租户端：分页查询资金流水（timeField 仅 createdAt，sortBy 支持 createdAt / deltaAmount） */
export function listSettlementLedger(
  params: SettlementLedgerListQuery = {},
): Promise<PageResult<LedgerEntryView>> {
  return tenantRequest<PageResult<LedgerEntryView>>({
    url: '/settlement/ledger',
    method: 'get',
    params,
  })
}
