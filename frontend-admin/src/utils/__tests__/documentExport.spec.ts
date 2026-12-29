import { describe, expect, it } from 'vitest'
import {
  buildDocumentExportParams,
  buildDocumentFilterQuery,
  prepareExportRequest,
  type DocumentDraftQuery,
} from '@/utils/documentExport'

const DEFAULT_DRAFT: DocumentDraftQuery = {
  timeField: 'createdAt',
  from: undefined,
  to: undefined,
  sortBy: 'createdAt',
  sortDir: 'DESC',
}

describe('documentExport', () => {
  it('导出参数始终使用当前草稿时间范围与排序，覆盖陈旧业务参数', () => {
    const draft: DocumentDraftQuery = {
      timeField: 'paidAt',
      from: '2026-12-01T00:00:00',
      to: '2026-12-31T00:00:00',
      sortBy: 'paidAt',
      sortDir: 'ASC',
    }
    const params = buildDocumentExportParams(draft, {
      orderNo: 'DMO20260001',
      from: '2026-01-01T00:00:00',
      to: '2026-01-02T00:00:00',
    })
    expect(params).toMatchObject({
      orderNo: 'DMO20260001',
      timeField: 'paidAt',
      from: '2026-12-01T00:00:00',
      to: '2026-12-31T00:00:00',
      sortBy: 'paidAt',
      sortDir: 'ASC',
    })
  })

  it('未点查询就改选时间范围，直接导出校验与请求均使用当前草稿', () => {
    const draft: DocumentDraftQuery = {
      ...DEFAULT_DRAFT,
      from: '2026-11-01T00:00:00',
      to: '2026-11-30T00:00:00',
    }
    const params = buildDocumentExportParams(draft)
    const prepared = prepareExportRequest(params)
    expect(prepared.valid).toBe(true)
    expect(prepared.params.from).toBe('2026-11-01T00:00:00')
    expect(prepared.params.to).toBe('2026-11-30T00:00:00')
  })

  it('未点查询就选择超过 93 天的草稿范围，直接导出被预检拦截且保留当前草稿参数', () => {
    const draft: DocumentDraftQuery = {
      ...DEFAULT_DRAFT,
      from: '2026-01-01T00:00:00',
      to: '2026-04-05T00:00:00',
    }
    const params = buildDocumentExportParams(draft, {
      from: '2026-01-01T00:00:00',
      to: '2026-03-01T00:00:00',
    })
    const prepared = prepareExportRequest(params)
    expect(prepared.valid).toBe(false)
    expect(prepared.reason).toContain('93')
    expect(prepared.params.from).toBe('2026-01-01T00:00:00')
    expect(prepared.params.to).toBe('2026-04-05T00:00:00')
  })

  it('缺失时间范围时预检拦截', () => {
    const prepared = prepareExportRequest(buildDocumentExportParams(DEFAULT_DRAFT))
    expect(prepared.valid).toBe(false)
    expect(prepared.reason).toContain('必须同时选择')
  })

  it('显式 from/to 覆盖参数中的同名字段', () => {
    const params = buildDocumentExportParams({
      ...DEFAULT_DRAFT,
      from: '2026-01-01T00:00:00',
      to: '2026-02-01T00:00:00',
    })
    const prepared = prepareExportRequest(params, { from: '2026-01-15T00:00:00' })
    expect(prepared.valid).toBe(true)
    expect(prepared.params.from).toBe('2026-01-15T00:00:00')
    expect(prepared.params.to).toBe('2026-02-01T00:00:00')
  })

  it('buildDocumentFilterQuery 仅复制草稿查询字段', () => {
    const draft: DocumentDraftQuery = {
      timeField: 'createdAt',
      from: '2026-12-01T00:00:00',
      to: '2026-12-02T00:00:00',
      sortBy: 'createdAt',
      sortDir: 'DESC',
    }
    expect(buildDocumentFilterQuery(draft)).toEqual(draft)
  })
})
