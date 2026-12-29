import { describe, expect, it } from 'vitest'
import { EXPORT_MAX_DAYS, formatLocalDateTime, validateExportRange } from '@/utils/time'

describe('formatLocalDateTime', () => {
  it('输出 LocalDateTime 要求的 ISO 格式', () => {
    expect(formatLocalDateTime(new Date(2026, 0, 2, 3, 4, 5))).toBe('2026-01-02T03:04:05')
  })

  it('非法日期返回空字符串', () => {
    expect(formatLocalDateTime(new Date('invalid'))).toBe('')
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
