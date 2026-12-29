import { describe, expect, it } from 'vitest'
import {
  formatBpsToPercent,
  formatCentsToYuan,
  parsePercentToBps,
  parseYuanToCents,
} from '@/utils/format'

describe('formatCentsToYuan', () => {
  it('分转元保留两位小数', () => {
    expect(formatCentsToYuan(12345)).toBe('123.45')
    expect(formatCentsToYuan(1)).toBe('0.01')
  })

  it('处理 0 与负数', () => {
    expect(formatCentsToYuan(0)).toBe('0.00')
    expect(formatCentsToYuan(-12345)).toBe('-123.45')
    expect(formatCentsToYuan(-5)).toBe('-0.05')
  })

  it('大额整型分不丢精度', () => {
    expect(formatCentsToYuan(123456789012345)).toBe('1234567890123.45')
  })

  it('空值与非有限数返回占位符', () => {
    expect(formatCentsToYuan(null)).toBe('-')
    expect(formatCentsToYuan(undefined)).toBe('-')
    expect(formatCentsToYuan(Number.NaN)).toBe('-')
  })
})

describe('parseYuanToCents', () => {
  it('元转分处理 0、负数与小数', () => {
    expect(parseYuanToCents('0')).toBe(0)
    expect(parseYuanToCents('-12.34')).toBe(-1234)
    expect(parseYuanToCents('0.01')).toBe(1)
  })

  it('规避 0.1 + 0.2 浮点误差', () => {
    expect(parseYuanToCents(0.1 + 0.2)).toBe(30)
  })

  it('大额整型元不丢精度', () => {
    expect(parseYuanToCents('1234567890123.45')).toBe(123456789012345)
  })

  it('四舍五入超出精度部分', () => {
    expect(parseYuanToCents('1.005')).toBe(101)
    expect(parseYuanToCents('1.004')).toBe(100)
  })
})

describe('万分比与百分比转换', () => {
  it('万分比格式化为百分比', () => {
    expect(formatBpsToPercent(1250)).toBe('12.50%')
    expect(formatBpsToPercent(1)).toBe('0.01%')
    expect(formatBpsToPercent(0)).toBe('0.00%')
    expect(formatBpsToPercent(-1250)).toBe('-12.50%')
    expect(formatBpsToPercent(null)).toBe('-')
    expect(formatBpsToPercent(undefined)).toBe('-')
  })

  it('百分比解析为万分比', () => {
    expect(parsePercentToBps('12.5')).toBe(1250)
    expect(parsePercentToBps('0.01')).toBe(1)
    expect(parsePercentToBps('0')).toBe(0)
    expect(parsePercentToBps('-1.5')).toBe(-150)
    expect(parsePercentToBps(0.1 + 0.2)).toBe(30)
  })
})
