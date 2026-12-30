import { tenantRequest } from './http'
import type { DocumentQuery, PageResult, EntityId } from './types'

/** 订单行与逆向订单接口端点（对齐 TenantOrderController） */
export const ORDER_ITEM_ENDPOINTS = {
  list: '/orders/items',
  export: '/orders/items/export',
} as const

export const REVERSE_ORDER_ENDPOINTS = {
  list: '/reverse-orders',
  export: '/reverse-orders/export',
} as const

export type OrderStatus = 'PAID' | 'SHIPPED' | 'RECEIVED' | 'SETTLED' | 'CLOSED'

export type ReverseOrderStatus = 'PROCESSING' | 'REFUNDED' | 'CLOSED'

export type ReverseType = 'REFUND_ONLY' | 'RETURN_REFUND'

/** 租户端订单行分页查询参数（对齐 TenantOrderItemListQuery） */
export interface OrderItemQuery extends DocumentQuery {
  orderNo?: string
  externalOrderNo?: string
  distributorId?: EntityId
  orderStatus?: OrderStatus
  settlementHold?: boolean
  externalSkuId?: string
  externalCategoryId?: string
}

/** 租户端逆向订单分页查询参数（对齐 TenantReverseOrderListQuery） */
export interface ReverseOrderQuery extends DocumentQuery {
  reverseNo?: string
  externalReverseNo?: string
  orderId?: EntityId
  status?: ReverseOrderStatus
  reverseType?: ReverseType
}

/** 订单行列表视图（对齐 OrderItemRowView） */
export interface OrderItemRowView {
  itemId: EntityId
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
  orderNo: string
  externalOrderNo: string | null
  channelCode: string | null
  distributorId: EntityId
  orderStatus: OrderStatus
  paidAt: string | null
  shippedAt: string | null
  receivedAt: string | null
  settledAt: string | null
  closedAt: string | null
  orderCreatedAt: string | null
}

/** 逆向订单摘要视图（对齐 ReverseOrderSummaryView） */
export interface ReverseOrderSummaryView {
  reverseOrderId: EntityId
  reverseNo: string
  externalReverseNo: string | null
  orderId: EntityId
  distributorId: EntityId
  reverseType: ReverseType
  status: ReverseOrderStatus
  refundAmount: number
  hasItemDetail: boolean
  appliedAt: string | null
  refundedAt: string | null
  closedAt: string | null
  createdAt: string | null
}

/** 租户端：订单行分页查询 */
export function fetchOrderItems(params: OrderItemQuery): Promise<PageResult<OrderItemRowView>> {
  return tenantRequest<PageResult<OrderItemRowView>>({
    url: ORDER_ITEM_ENDPOINTS.list,
    method: 'get',
    params,
  })
}

/** 租户端：订单行详情 */
export function getOrderItem(itemId: EntityId): Promise<OrderItemRowView> {
  return tenantRequest<OrderItemRowView>({
    url: `${ORDER_ITEM_ENDPOINTS.list}/${itemId}`,
    method: 'get',
  })
}

/** 租户端：逆向订单分页查询 */
export function fetchReverseOrders(params: ReverseOrderQuery): Promise<PageResult<ReverseOrderSummaryView>> {
  return tenantRequest<PageResult<ReverseOrderSummaryView>>({
    url: REVERSE_ORDER_ENDPOINTS.list,
    method: 'get',
    params,
  })
}

/** 租户端：逆向订单详情 */
export function getReverseOrder(reverseOrderId: EntityId): Promise<ReverseOrderSummaryView> {
  return tenantRequest<ReverseOrderSummaryView>({
    url: `${REVERSE_ORDER_ENDPOINTS.list}/${reverseOrderId}`,
    method: 'get',
  })
}
