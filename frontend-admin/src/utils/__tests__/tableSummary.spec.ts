import { describe, expect, it } from 'vitest'
import { createSummaryMethod } from '@/utils/tableSummary'

describe('createSummaryMethod', () => {
  const columns = [
    { property: 'orderNo' },
    { property: 'quantity' },
    { property: 'paidAmount' },
    { property: 'rateBps' },
  ]

  it('第一列显示合计，仅汇总配置的金额列与数量列', () => {
    const method = createSummaryMethod({ moneyProps: ['paidAmount'], countProps: ['quantity'] })
    const result = method({
      columns,
      data: [
        { quantity: 2, paidAmount: 10000, rateBps: 500 },
        { quantity: 3, paidAmount: 25050, rateBps: 200 },
      ],
    })
    expect(result).toEqual(['合计', '5', '¥350.50', ''])
  })

  it('负数金额保留负号并放在货币符号前，空数据返回零值', () => {
    const method = createSummaryMethod({ moneyProps: ['paidAmount'] })
    expect(method({ columns, data: [{ paidAmount: -1500 }] })[2]).toBe('-¥15.00')
    expect(method({ columns, data: [] })[2]).toBe('¥0.00')
  })
})
