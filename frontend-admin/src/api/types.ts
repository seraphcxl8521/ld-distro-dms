/** 后端统一响应包装：code === 0 表示成功 */
export interface ApiResponse<T> {
  code: number
  message: string
  data: T
  traceId?: string | null
}

/** 后端统一分页响应结构 */
export interface PageResult<T> {
  items: T[]
  total: number
  pageNo: number
  pageSize: number
}

/** 通用分页查询参数 */
export interface PageQuery {
  pageNo?: number
  pageSize?: number
}

/** 排序方向 */
export type SortDir = 'ASC' | 'DESC'

/** 通用排序查询参数 */
export interface SortQuery {
  sortBy?: string
  sortDir?: SortDir
}

/** 通用单据时间范围查询参数（左闭右开 [from, to)） */
export interface TimeRangeQuery {
  timeField?: string
  from?: string
  to?: string
}

/** 单据列表通用查询参数 */
export interface DocumentQuery extends PageQuery, SortQuery, TimeRangeQuery {}
