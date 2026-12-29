import { describe, expect, it } from 'vitest'
import {
  EXPORT_MAX_DAYS,
  dateRangeToTimeRange,
  formatLocalDateTime,
  getQuickDateRange,
  validateExportRange,
} from '@/utils/time'

describe('formatLocalDateTime', () => {
  it('输出 LocalDateTime 要求的 ISO 格式', () => {
    expect(formatLocalDateTime(new Date(2026, 0, 2, 3, 4, 5))).toBe('2026-01-02T03:04:05')
  })

  it('非法日期返回空字符串', () => {
    expect(formatLocalDateTime(new Date('invalid'))).toBe('')
  })
})

describe('getQuickDateRange', () => {
  it('近 7 天含今天并返回本地日历天边界', () => {
    const [start, end] = getQuickDateRange('7d', new Date(2026, 0, 8, 15, 30))
    expect(formatLocalDateTime(start)).toBe('2026-01-02T00:00:00')
    expect(formatLocalDateTime(end)).toBe('2026-01-08T00:00:00')
  })

  it('今日与昨日区间起止为同一天', () => {
    const [start, end] = getQuickDateRange('today', new Date(2026, 0, 8, 15, 30))
    expect(formatLocalDateTime(start)).toBe('2026-01-08T00:00:00')
    expect(formatLocalDateTime(end)).toBe('2026-01-08T00:00:00')
    const [yStart, yEnd] = getQuickDateRange('yesterday', new Date(2026, 0, 8, 15, 30))
    expect(formatLocalDateTime(yStart)).toBe('2026-01-07T00:00:00')
    expect(formatLocalDateTime(yEnd)).toBe('2026-01-07T00:00:00')
  })

  it('本月与上月区间覆盖整月边界', () => {
    const [start, end] = getQuickDateRange('thisMonth', new Date(2026, 0, 8, 15, 30))
    expect(formatLocalDateTime(start)).toBe('2026-01-01T00:00:00')
    expect(formatLocalDateTime(end)).toBe('2026-01-08T00:00:00')
    const [lastStart, lastEnd] = getQuickDateRange('lastMonth', new Date(2026, 0, 8, 15, 30))
    expect(formatLocalDateTime(lastStart)).toBe('2025-12-01T00:00:00')
    expect(formatLocalDateTime(lastEnd)).toBe('2025-12-31T00:00:00')
  })
})

describe('dateRangeToTimeRange', () => {
  it('日期范围含首尾并转换为左闭右开时间区间', () => {
    expect(dateRangeToTimeRange('2026-01-01', '2026-01-07')).toEqual({
      from: '2026-01-01T00:00:00',
      to: '2026-01-08T00:00:00',
    })
  })

  it('跨月边界正确进位', () => {
    expect(dateRangeToTimeRange('2026-01-30', '2026-01-31')).toEqual({
      from: '2026-01-30T00:00:00',
      to: '2026-02-01T00:00:00',
    })
  })
})

describe('validateExportRange', () => {
  it('接受 from 早于 to 的合法范围', () => {
    expect(validateExportRange('2026-01-01T00:00:00', '2026-01-02T00:00:00')).toEqual({ valid: true })
  })

  it('拒绝缺失时间', () => {
    expect(validateExportRange('', '2026-01-01T00:00:00').valid).toBe(false)
    expect(validateExportRange('2026-01-01T00:00:00').valid).toBe(false)
  })

  it('拒绝非法时间格式', () => {
    expect(validateExportRange('2026-02-30T00:00:00', '2026-03-01T00:00:00').valid).toBe(false)
    expect(validateExportRange('2026/01/01', '2026-01-02T00:00:00').valid).toBe(false)
  })

  it('要求 from 必须早于 to', () => {
    expect(validateExportRange('2026-01-02T00:00:00', '2026-01-01T00:00:00').valid).toBe(false)
    expect(validateExportRange('2026-01-01T00:00:00', '2026-01-01T00:00:00').valid).toBe(false)
  })

  it('刚好 93 天通过', () => {
    expect(EXPORT_MAX_DAYS).toBe(93)
    expect(validateExportRange('2026-01-01T00:00:00', '2026-04-04T00:00:00')).toEqual({ valid: true })
  })

  it('94 天被拒绝', () => {
    const result = validateExportRange('2026-01-01T00:00:00', '2026-04-05T00:00:00')
    expect(result.valid).toBe(false)
    expect(result.reason).toContain('93')
  })
})
