import { describe, expect, it } from 'vitest'
import {
  parseContentDispositionFilename,
  parseExportError,
  parseRetryAfter,
} from '@/utils/download'

describe('parseContentDispositionFilename', () => {
  it('优先解析 UTF-8 filename*', () => {
    const header = `attachment; filename="fallback.csv"; filename*=UTF-8''%E5%AF%BC%E5%87%BA%E6%98%8E%E7%BB%86.csv`
    expect(parseContentDispositionFilename(header)).toBe('导出明细.csv')
  })

  it('filename* 解码失败时回退到普通 filename', () => {
    const header = `attachment; filename="fallback.csv"; filename*=UTF-8''%E0%A4%A`
    expect(parseContentDispositionFilename(header)).toBe('fallback.csv')
  })

  it('解析普通 filename，空头返回 null', () => {
    expect(parseContentDispositionFilename('attachment; filename="report.csv"')).toBe('report.csv')
    expect(parseContentDispositionFilename(null)).toBeNull()
    expect(parseContentDispositionFilename('')).toBeNull()
  })
})

describe('parseRetryAfter', () => {
  it('解析秒数', () => {
    expect(parseRetryAfter('120')).toBe(120)
    expect(parseRetryAfter(30)).toBe(30)
    expect(parseRetryAfter(5.9)).toBe(5)
  })

  it('缺失、非法或非正数返回 0', () => {
    expect(parseRetryAfter(null)).toBe(0)
    expect(parseRetryAfter(undefined)).toBe(0)
    expect(parseRetryAfter('')).toBe(0)
    expect(parseRetryAfter('abc')).toBe(0)
    expect(parseRetryAfter('0')).toBe(0)
    expect(parseRetryAfter(-1)).toBe(0)
  })
})

describe('parseExportError', () => {
  it('识别 42219 行数超限', () => {
    const info = parseExportError(JSON.stringify({ code: 42219, message: '导出数据量超过上限' }))
    expect(info.kind).toBe('row_limit')
    expect(info.code).toBe(42219)
    expect(info.rowLimitExceeded).toBe(true)
    expect(info.rateLimited).toBe(false)
    expect(info.message).toBe('导出数据量超过上限')
  })

  it('识别 42900 限流', () => {
    const info = parseExportError({ code: 42900, message: '请求过于频繁' })
    expect(info.kind).toBe('rate_limited')
    expect(info.code).toBe(42900)
    expect(info.rateLimited).toBe(true)
    expect(info.rowLimitExceeded).toBe(false)
  })

  it('字符串编码也可识别', () => {
    expect(parseExportError({ code: '42219' }).kind).toBe('row_limit')
    expect(parseExportError({ code: '42900' }).kind).toBe('rate_limited')
  })

  it('其他错误归类为 unknown', () => {
    expect(parseExportError(JSON.stringify({ code: 50000, message: '服务异常' })).kind).toBe('unknown')
    expect(parseExportError('纯文本错误').kind).toBe('unknown')
    expect(parseExportError('').kind).toBe('unknown')
  })
})
