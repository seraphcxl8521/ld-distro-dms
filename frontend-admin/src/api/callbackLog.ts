import { tenantRequest } from './http'
import type { PageQuery, PageResult, SortDir, EntityId } from './types'

/** 外部回调事件类型（对齐 CallbackEventType） */
export type CallbackEventType =
  | 'ORDER_PAID'
  | 'ORDER_SHIPPED'
  | 'ORDER_RECEIVED'
  | 'ORDER_COMPLETED'
  | 'REVERSE_APPLIED'
  | 'REVERSE_REFUNDED'
  | 'REVERSE_CLOSED'

/** 回调日志处理状态（对齐 CallbackProcessStatus） */
export type CallbackProcessStatus = 'RECEIVED' | 'PROCESSED' | 'FAILED'

/** 后端排序白名单：仅允许 createdAt / id，默认 id */
export const CALLBACK_SORT_BY_WHITELIST = ['createdAt', 'id'] as const
export type CallbackSortBy = (typeof CALLBACK_SORT_BY_WHITELIST)[number]

export function isCallbackSortBy(value: string): value is CallbackSortBy {
  return (CALLBACK_SORT_BY_WHITELIST as readonly string[]).includes(value)
}

/** 回调日志分页查询参数：from/to 固定按 createdAt 过滤，左闭右开 [from, to) */
export interface CallbackLogQuery extends PageQuery {
  channelCode?: string
  eventType?: CallbackEventType
  processStatus?: CallbackProcessStatus
  eventId?: string
  from?: string
  to?: string
  sortBy?: CallbackSortBy
  sortDir?: SortDir
}

/** 回调日志分页列表项（不含原文与结果摘要） */
export interface CallbackLogItemView {
  id: EntityId
  channelCode: string
  eventId: string
  eventType: CallbackEventType
  processStatus: CallbackProcessStatus
  errorMessage: string | null
  createdAt: string
  updatedAt: string
}

/** 回调日志详情（含脱敏后的回调原文与首次处理结果摘要） */
export interface CallbackLogDetailView extends CallbackLogItemView {
  payloadJson: string
  resultSummaryJson: string | null
}

/** 租户端：回调日志分页列表 */
export function listCallbackLogs(query: CallbackLogQuery): Promise<PageResult<CallbackLogItemView>> {
  return tenantRequest<PageResult<CallbackLogItemView>>({
    url: '/integration/callbacks',
    method: 'get',
    params: query,
  })
}

/** 租户端：回调日志详情 */
export function getCallbackLogDetail(id: EntityId): Promise<CallbackLogDetailView> {
  return tenantRequest<CallbackLogDetailView>({
    url: `/integration/callbacks/${id}`,
    method: 'get',
  })
}
