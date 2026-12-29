import { tenantRequest } from './http'
import type { DocumentQuery, PageResult, EntityId } from './types'

/** 提现申请状态（对齐 WithdrawalStatus） */
export type WithdrawalStatus =
  | 'PENDING_REVIEW'
  | 'APPROVED'
  | 'REJECTED'
  | 'PAYING'
  | 'PAID'
  | 'PAY_FAILED'
  | 'TERMINATED'

/** 打款渠道（对齐 PayoutChannel） */
export type PayoutChannel = 'WECHAT' | 'ALIPAY' | 'BANK'

/** 打款执行单状态（对齐 PayoutOrderStatus） */
export type PayoutOrderStatus = 'INIT' | 'PAYING' | 'PAID' | 'PAY_FAILED'

export type StatusBadgeTone = 'success' | 'warning' | 'error' | 'info' | 'neutral'

/** 提现申请摘要视图（对齐 WithdrawalSummaryView，仅携带脱敏收款信息） */
export interface WithdrawalSummaryView {
  id: EntityId
  withdrawNo: string
  distributorId: EntityId
  accountId: EntityId
  applyAmount: number
  feeAmount: number
  actualAmount: number
  payoutChannel: PayoutChannel
  payeeInfoMasked: string
  status: WithdrawalStatus
  reviewerId: EntityId | null
  reviewedAt: string | null
  paidAt: string | null
  terminatedAt: string | null
  rejectOrTerminateReason: string | null
  createdAt: string
  updatedAt: string | null
}

/** 打款执行单只读视图（对齐 PayoutOrderView） */
export interface PayoutOrderView {
  id: EntityId
  payoutNo: string
  withdrawalId: EntityId
  attemptNo: number
  payoutChannel: PayoutChannel
  amount: number
  channelTradeNo: string | null
  status: PayoutOrderStatus
  failCode: string | null
  failMessage: string | null
  nextQueryAt: string | null
  paidAt: string | null
  failedAt: string | null
  createdAt: string
}

/** 提现申请详情视图（对齐 WithdrawalDetailView） */
export interface WithdrawalDetailView {
  withdrawal: WithdrawalSummaryView
  payoutAttempts: PayoutOrderView[]
}

/** 收款结构化明文（对齐 PayeeInfo） */
export interface PayeeInfo {
  openId?: string | null
  account?: string | null
  bankName?: string | null
  cardNo?: string | null
  realName?: string | null
  accountName?: string | null
}

/** 收款信息明文视图（对齐 PayeePlaintextView） */
export interface PayeePlaintextView {
  withdrawalId: EntityId
  withdrawNo: string
  payoutChannel: PayoutChannel
  payeeInfo: PayeeInfo
}

/** 提现申请操作结果（对齐 WithdrawalOperationResult） */
export interface WithdrawalOperationResult {
  withdrawalId: EntityId
  withdrawNo: string
  status: WithdrawalStatus
  applyAmount: number
  feeAmount: number
  actualAmount: number
  autoApproved: boolean
}

/** 打款执行结果（对齐 PayoutExecutionResult） */
export interface PayoutExecutionResult {
  withdrawalId: EntityId
  payoutOrderId: EntityId
  payoutNo: string
  attemptNo: number
  payoutStatus: PayoutOrderStatus
  withdrawalStatus: WithdrawalStatus
  channelTradeNo: string | null
  failCode: string | null
  failMessage: string | null
}

/** 提现申请分页查询参数（timeField 仅支持 createdAt/reviewedAt/paidAt/terminatedAt） */
export interface WithdrawalListQuery extends DocumentQuery {
  distributorId?: EntityId
  status?: WithdrawalStatus
  payoutChannel?: PayoutChannel
  withdrawNo?: string
}

export const WITHDRAWAL_STATUS_META: Record<WithdrawalStatus, { label: string; tone: StatusBadgeTone }> = {
  PENDING_REVIEW: { label: '待审核', tone: 'warning' },
  APPROVED: { label: '已通过', tone: 'info' },
  REJECTED: { label: '已拒绝', tone: 'error' },
  PAYING: { label: '打款中', tone: 'info' },
  PAID: { label: '已打款', tone: 'success' },
  PAY_FAILED: { label: '打款失败', tone: 'error' },
  TERMINATED: { label: '已终止', tone: 'neutral' },
}

export const PAYOUT_ORDER_STATUS_META: Record<PayoutOrderStatus, { label: string; tone: StatusBadgeTone }> = {
  INIT: { label: '待发起', tone: 'neutral' },
  PAYING: { label: '打款中', tone: 'info' },
  PAID: { label: '打款成功', tone: 'success' },
  PAY_FAILED: { label: '打款失败', tone: 'error' },
}

export const PAYOUT_CHANNEL_LABELS: Record<PayoutChannel, string> = {
  WECHAT: '微信',
  ALIPAY: '支付宝',
  BANK: '银行卡',
}

/** 后端 LocalDateTime ISO 字符串格式化为 yyyy-MM-dd HH:mm:ss */
export function formatDateTime(value?: string | null): string {
  if (!value) return '-'
  return value.replace('T', ' ').replace(/\.\d+$/, '').slice(0, 19)
}

/** 分页查询提现申请 */
export function listWithdrawals(params: WithdrawalListQuery): Promise<PageResult<WithdrawalSummaryView>> {
  return tenantRequest<PageResult<WithdrawalSummaryView>>({
    url: '/settlement/withdrawals',
    method: 'get',
    params,
  })
}

/** 查询提现申请详情（摘要 + 按 attemptNo 升序的打款执行单列表） */
export function getWithdrawalDetail(id: EntityId): Promise<WithdrawalDetailView> {
  return tenantRequest<WithdrawalDetailView>({
    url: `/settlement/withdrawals/${id}`,
    method: 'get',
  })
}

/** 受控查看收款人明文（需 pii:decrypt，后端记录审计日志） */
export function getPayeePlaintext(id: EntityId): Promise<PayeePlaintextView> {
  return tenantRequest<PayeePlaintextView>({
    url: `/settlement/withdrawals/${id}/payee-plaintext`,
    method: 'get',
  })
}

/** 审批通过并触发打款（需 withdrawal:approve） */
export function approveWithdrawal(id: EntityId): Promise<PayoutExecutionResult> {
  return tenantRequest<PayoutExecutionResult>({
    url: `/settlement/withdrawals/${id}/approve`,
    method: 'post',
  })
}

/** 拒绝提现申请（需 withdrawal:approve） */
export function rejectWithdrawal(id: EntityId, reason: string): Promise<WithdrawalOperationResult> {
  return tenantRequest<WithdrawalOperationResult>({
    url: `/settlement/withdrawals/${id}/reject`,
    method: 'post',
    data: { reason },
  })
}

/** 终止打款失败的提现申请（需 withdrawal:approve） */
export function terminateWithdrawal(id: EntityId, reason: string): Promise<WithdrawalOperationResult> {
  return tenantRequest<WithdrawalOperationResult>({
    url: `/settlement/withdrawals/${id}/terminate`,
    method: 'post',
    data: { reason },
  })
}

/** 原单重试打款（需 payout:retry） */
export function retryPayout(id: EntityId): Promise<PayoutExecutionResult> {
  return tenantRequest<PayoutExecutionResult>({
    url: `/settlement/withdrawals/${id}/retry-payout`,
    method: 'post',
  })
}
