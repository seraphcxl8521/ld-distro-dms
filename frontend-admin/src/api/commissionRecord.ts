import { tenantRequest } from './http'
import type { DocumentQuery, PageResult, EntityId } from './types'

export interface CommissionFilterOption {
  label: string
  value: string
}

/** 分润类型：直推 / 间推 / 等级极差 */
export type CommissionType = 'DIRECT' | 'INDIRECT' | 'TIER_DIFF'

/** 分润状态：待结算 / 已结算 / 已全额冲正 */
export type CommissionStatus = 'PENDING' | 'SETTLED' | 'FULLY_REVERSED'

/** 冲正来源状态：扣减冻结余额 / 扣减可提现余额 */
export type ReversalSourceStatus = 'FROZEN' | 'SETTLED'

/** 正向分润明细只读视图 */
export interface CommissionRecordView {
  id: EntityId
  orderId: EntityId
  orderItemId: EntityId
  beneficiaryDistributorId: EntityId
  commissionType: CommissionType
  depthLevel: number
  /** 分润基数（分） */
  commissionableAmount: number
  /** 分润比例（万分比） */
  rateBps: number
  /** 分润金额（分） */
  commissionAmount: number
  /** 累计已冲正金额（分） */
  reversedAmount: number
  status: CommissionStatus
  settledAt: string | null
  reversedAt: string | null
  createdAt: string
  updatedAt: string | null
}

/** 单条分润明细详情：明细与关联冲正流水 */
export interface CommissionRecordDetailView {
  record: CommissionRecordView
  reversals: CommissionReversalView[]
}

/** 分润冲正流水只读视图 */
export interface CommissionReversalView {
  id: EntityId
  reverseOrderId: EntityId
  orderId: EntityId
  orderItemId: EntityId
  commissionRecordId: EntityId
  beneficiaryDistributorId: EntityId
  /** 冲正金额（分） */
  reversalAmount: number
  sourceStatus: ReversalSourceStatus
  createdAt: string
  updatedAt: string | null
}

/** 分润明细分页查询（timeField：createdAt/settledAt/reversedAt） */
export interface CommissionRecordQuery extends DocumentQuery {
  orderId?: EntityId
  beneficiaryDistributorId?: EntityId
  status?: CommissionStatus
  commissionType?: CommissionType
}

/** 分润冲正流水分页查询（timeField：createdAt） */
export interface CommissionReversalQuery extends DocumentQuery {
  orderId?: EntityId
  reverseOrderId?: EntityId
  beneficiaryDistributorId?: EntityId
  sourceStatus?: ReversalSourceStatus
}

/** 分润明细 timeField 服务端白名单 */
export const COMMISSION_RECORD_TIME_FIELD_OPTIONS: CommissionFilterOption[] = [
  { label: '生成时间', value: 'createdAt' },
  { label: '结算完成时间', value: 'settledAt' },
  { label: '全额冲正时间', value: 'reversedAt' },
]

/** 分润明细 sortBy 服务端白名单 */
export const COMMISSION_RECORD_SORT_BY_OPTIONS: CommissionFilterOption[] = [
  { label: '生成时间', value: 'createdAt' },
  { label: '分润金额', value: 'commissionAmount' },
  { label: '累计冲正金额', value: 'reversedAmount' },
  { label: '结算完成时间', value: 'settledAt' },
  { label: '全额冲正时间', value: 'reversedAt' },
  { label: '更新时间', value: 'updatedAt' },
  { label: '明细 ID', value: 'id' },
]

/** 分润冲正 timeField 服务端白名单 */
export const COMMISSION_REVERSAL_TIME_FIELD_OPTIONS: CommissionFilterOption[] = [
  { label: '冲正时间', value: 'createdAt' },
]

/** 分润冲正 sortBy 服务端白名单 */
export const COMMISSION_REVERSAL_SORT_BY_OPTIONS: CommissionFilterOption[] = [
  { label: '冲正时间', value: 'createdAt' },
  { label: '冲正金额', value: 'reversalAmount' },
  { label: '更新时间', value: 'updatedAt' },
  { label: '冲正流水 ID', value: 'id' },
]

export const COMMISSION_TYPE_OPTIONS: { label: string; value: CommissionType }[] = [
  { label: '直推', value: 'DIRECT' },
  { label: '间推', value: 'INDIRECT' },
  { label: '等级极差', value: 'TIER_DIFF' },
]

export const COMMISSION_STATUS_OPTIONS: { label: string; value: CommissionStatus }[] = [
  { label: '待结算', value: 'PENDING' },
  { label: '已结算', value: 'SETTLED' },
  { label: '已全额冲正', value: 'FULLY_REVERSED' },
]

export const REVERSAL_SOURCE_STATUS_OPTIONS: { label: string; value: ReversalSourceStatus }[] = [
  { label: '扣减冻结余额', value: 'FROZEN' },
  { label: '扣减可提现余额', value: 'SETTLED' },
]

export const COMMISSION_TYPE_LABELS: Record<CommissionType, string> = {
  DIRECT: '直推',
  INDIRECT: '间推',
  TIER_DIFF: '等级极差',
}

export const COMMISSION_STATUS_LABELS: Record<CommissionStatus, string> = {
  PENDING: '待结算',
  SETTLED: '已结算',
  FULLY_REVERSED: '已全额冲正',
}

export const REVERSAL_SOURCE_STATUS_LABELS: Record<ReversalSourceStatus, string> = {
  FROZEN: '扣减冻结余额',
  SETTLED: '扣减可提现余额',
}

function cleanParams<T extends Record<string, unknown>>(params: T): Record<string, string | number> {
  const result: Record<string, string | number> = {}
  for (const [key, value] of Object.entries(params)) {
    if (value === undefined || value === null || value === '') continue
    result[key] = typeof value === 'number' ? value : String(value)
  }
  return result
}

/** 分页查询分润明细 */
export function listCommissionRecords(query: CommissionRecordQuery): Promise<PageResult<CommissionRecordView>> {
  return tenantRequest<PageResult<CommissionRecordView>>({
    url: '/commission/records',
    method: 'get',
    params: cleanParams({ ...query }),
  })
}

/** 查询单条分润明细详情及关联冲正流水 */
export function getCommissionRecordDetail(recordId: EntityId): Promise<CommissionRecordDetailView> {
  return tenantRequest<CommissionRecordDetailView>({
    url: `/commission/records/${recordId}`,
    method: 'get',
  })
}

/** 分页查询分润冲正流水 */
export function listCommissionReversals(
  query: CommissionReversalQuery,
): Promise<PageResult<CommissionReversalView>> {
  return tenantRequest<PageResult<CommissionReversalView>>({
    url: '/commission/reversals',
    method: 'get',
    params: cleanParams({ ...query }),
  })
}
