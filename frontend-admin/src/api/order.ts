import { tenantRequest } from './http'
import type { DocumentQuery, PageResult, EntityId } from './types'

/** 正向分销订单状态 */
export type OrderStatus = 'PAID' | 'SHIPPED' | 'RECEIVED' | 'SETTLED' | 'CLOSED'

/** 逆向售后单状态 */
export type ReverseOrderStatus = 'PROCESSING' | 'REFUNDED' | 'CLOSED'

/** 逆向类型 */
export type ReverseType = 'REFUND_ONLY' | 'RETURN_REFUND'

/** 分销商状态（归因快照链路内） */
export type DistributorStatus = 'PENDING' | 'ACTIVE' | 'REJECTED' | 'FROZEN' | 'TERMINATED'

/** 租户端分销订单查询参数（对齐 TenantOrderController listOrders） */
export interface TenantOrderQuery extends DocumentQuery {
  orderNo?: string
  externalOrderNo?: string
  distributorId?: EntityId
  orderStatus?: OrderStatus
  settlementHold?: boolean
}

/** 分销订单摘要视图（对齐 OrderSummaryView） */
export interface OrderSummary {
  orderId: EntityId
  orderNo: string
  externalOrderNo: string | null
  channelCode: string
  distributorId: EntityId
  buyerExternalId: string | null
  isSelfPurchase: boolean | null
  totalPaidAmount: number
  freightAmount: number
  commissionableAmount: number
  refundedAmount: number
  orderStatus: OrderStatus
  settlementHold: boolean | null
  paidAt: string | null
  shippedAt: string | null
  receivedAt: string | null
  expectedSettleAt: string | null
  settledAt: string | null
  closedAt: string | null
  createdAt: string | null
}

/** 订单行 SKU 明细视图（对齐 OrderItemView） */
export interface OrderItem {
  orderItemId: EntityId
  orderId: EntityId
  externalItemId: string | null
  externalSkuId: string | null
  externalCategoryId: string | null
  skuName: string | null
  quantity: number
  paidAmount: number
  commissionableAmount: number
  refundedQuantity: number
  refundedAmount: number
  createdAt: string | null
}

/** 归因快照链路节点（对齐 AttributionNodeView） */
export interface AttributionNode {
  distributorId: EntityId
  level: number
  tierId: EntityId | null
  tierLevel: number
  status: DistributorStatus | string | null
}

/** 下单时刻归因快照视图（对齐 AttributionSnapshotView） */
export interface AttributionSnapshot {
  snapshotId: EntityId
  orderId: EntityId
  directDistributorId: EntityId
  selfPurchaseEnabled: boolean | null
  ruleVersion: string | null
  chain: AttributionNode[]
  createdAt: string | null
}

/** 逆向售后单摘要视图（对齐 ReverseOrderSummaryView） */
export interface ReverseOrderSummary {
  reverseOrderId: EntityId
  reverseNo: string
  externalReverseNo: string | null
  orderId: EntityId
  reverseType: ReverseType
  status: ReverseOrderStatus
  refundAmount: number
  hasItemDetail: boolean
  appliedAt: string | null
  refundedAt: string | null
  closedAt: string | null
  createdAt: string | null
}

/** 订单详情视图（对齐 OrderDetailView） */
export interface OrderDetail {
  order: OrderSummary
  items: OrderItem[]
  attributionSnapshot: AttributionSnapshot | null
  reverseOrders: ReverseOrderSummary[]
}

/** timeField 白名单与展示文案（对齐 OrderQueryFields.OrderTimeField） */
export const ORDER_TIME_FIELD_OPTIONS = [
  { label: '创建时间', value: 'createdAt' },
  { label: '支付时间', value: 'paidAt' },
  { label: '发货时间', value: 'shippedAt' },
  { label: '确认收货时间', value: 'receivedAt' },
  { label: '预计结算时间', value: 'expectedSettleAt' },
  { label: '实际结算时间', value: 'settledAt' },
  { label: '关闭时间', value: 'closedAt' },
]

/** sortBy 白名单与展示文案（对齐 OrderQueryFields.OrderSortField） */
export const ORDER_SORT_BY_OPTIONS = [
  ...ORDER_TIME_FIELD_OPTIONS,
  { label: '实付总额', value: 'totalPaidAmount' },
  { label: '可分润金额', value: 'commissionableAmount' },
]

/** 订单状态选项 */
export const ORDER_STATUS_OPTIONS: { label: string; value: OrderStatus }[] = [
  { label: '已支付', value: 'PAID' },
  { label: '已发货', value: 'SHIPPED' },
  { label: '已收货', value: 'RECEIVED' },
  { label: '已结算', value: 'SETTLED' },
  { label: '已关闭', value: 'CLOSED' },
]

/** 租户端：分销订单分页列表 */
export function listTenantOrders(params: TenantOrderQuery): Promise<PageResult<OrderSummary>> {
  return tenantRequest<PageResult<OrderSummary>>({ url: '/orders', method: 'get', params })
}

/** 租户端：分销订单详情 */
export function getTenantOrderDetail(orderId: EntityId): Promise<OrderDetail> {
  return tenantRequest<OrderDetail>({ url: `/orders/${orderId}`, method: 'get' })
}
