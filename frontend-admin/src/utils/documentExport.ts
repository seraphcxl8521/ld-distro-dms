import type { ExportQueryParams } from '@/api/http'
import type { SortDir } from '@/api/types'
import { validateExportRange } from '@/utils/time'

/** 单据筛选栏草稿查询参数（from/to 语义为左闭右开 [from, to)） */
export interface DocumentDraftQuery {
  timeField: string
  from: string | undefined
  to: string | undefined
  sortBy: string
  sortDir: SortDir
}

/** 从草稿状态构建筛选查询，供筛选栏/单据页复用 */
export function buildDocumentFilterQuery(draft: DocumentDraftQuery): DocumentDraftQuery {
  return {
    timeField: draft.timeField,
    from: draft.from,
    to: draft.to,
    sortBy: draft.sortBy,
    sortDir: draft.sortDir,
  }
}

/** 以当前草稿的时间/排序字段覆盖业务参数，避免导出读取陈旧的已查询条件 */
export function buildDocumentExportParams(
  draft: DocumentDraftQuery,
  businessParams: ExportQueryParams = {},
): ExportQueryParams {
  return {
    ...businessParams,
    ...buildDocumentFilterQuery(draft),
  }
}

export interface ExportRequestPreparation {
  valid: boolean
  reason?: string
  params: ExportQueryParams
}

function readStringParam(value: ExportQueryParams[string]): string | undefined {
  return typeof value === 'string' && value.trim() ? value : undefined
}

/**
 * 导出前准备：解析生效时间范围并校验（非空、from < to、跨度 <= 93 天）。
 * 显式 props 优先于 params 中的同名字段，校验失败时 params 仍保留当前草稿值。
 */
export function prepareExportRequest(
  params: ExportQueryParams,
  overrides: { from?: string; to?: string } = {},
): ExportRequestPreparation {
  const from = overrides.from !== undefined ? overrides.from : readStringParam(params.from)
  const to = overrides.to !== undefined ? overrides.to : readStringParam(params.to)
  const merged: ExportQueryParams = { ...params, from, to }
  const validation = validateExportRange(from, to)
  if (!validation.valid) {
    return { valid: false, reason: validation.reason, params: merged }
  }
  return { valid: true, params: merged }
}
