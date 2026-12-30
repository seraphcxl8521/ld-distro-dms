import { tenantRequest } from './http'
import type { EntityId, PageQuery, PageResult, SortQuery, TimeRangeQuery } from './types'

/** 操作日志查询参数：from/to 按操作时间 createdAt 左闭右开过滤 */
export interface AuditLogQuery extends PageQuery, SortQuery, TimeRangeQuery {
  operatorId?: number
  channel?: string
  action?: string
  result?: string
}

/** 操作日志只读视图（对齐 AuditLogItemView） */
export interface AuditLogItemView {
  id: EntityId
  channel: string
  operatorId: EntityId | null
  action: string
  targetType: string
  targetId: string | null
  result: string
  clientIp: string | null
  detail: string | null
  traceId: string | null
  createdAt: string
}

/** 租户端：操作日志分页查询 */
export function listAuditLogs(query: AuditLogQuery): Promise<PageResult<AuditLogItemView>> {
  return tenantRequest<PageResult<AuditLogItemView>>({
    url: '/audit-logs',
    method: 'get',
    params: query,
  })
}
