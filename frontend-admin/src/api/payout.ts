import { tenantRequest } from './http'
import type { DocumentQuery, PageResult, EntityId } from './types'

/** 打款渠道 */
export type PayoutChannel = 'WECHAT' | 'ALIPAY' | 'BANK'

/** 打款执行单状态 */
export type PayoutOrderStatus = 'INIT' | 'PAYING' | 'PAID' | 'PAY_FAILED'

/** 打款执行单只读视图（对齐 PayoutOrderView） */
export interface PayoutOrderView {
  id: EntityId
  payoutNo: string
  withdrawalId: EntityId
  attemptNo: number
  payoutChannel: PayoutChannel
  /** 打款金额（分） */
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

/** 租户端打款执行单分页查询条件 */
export interface PayoutListQuery extends DocumentQuery {
  payoutNo?: string
  withdrawalId?: EntityId
  payoutChannel?: PayoutChannel
  status?: PayoutOrderStatus
  channelTradeNo?: string
}

/** 租户端：打款执行单分页列表 */
export function fetchTenantPayouts(params: PayoutListQuery): Promise<PageResult<PayoutOrderView>> {
  return tenantRequest<PageResult<PayoutOrderView>>({
    url: '/settlement/payouts',
    method: 'get',
    params,
  })
}
