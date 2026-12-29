import { describe, expect, it } from 'vitest'
import { parseJsonPreservingIds } from '@/utils/json'

describe('parseJsonPreservingIds', () => {
  it('雪花 ID 保留为精确字符串，普通数字保持 number', () => {
    const parsed = parseJsonPreservingIds(
      '{"id":2137723410399944706,"distributorId":2137723311162712065,"total":1,"nested":{"withdrawNo":"WD2137723410395750402"}}',
    ) as Record<string, unknown>
    expect(parsed.id).toBe('2137723410399944706')
    expect(parsed.distributorId).toBe('2137723311162712065')
    expect(parsed.total).toBe(1)
    expect((parsed.nested as Record<string, unknown>).withdrawNo).toBe('WD2137723410395750402')
  })

  it('字符串内的长数字与转义引号不受影响', () => {
    const parsed = parseJsonPreservingIds('{"note":"订单 2137723410399944706 \\"x\\"","id":4001}') as Record<
      string,
      unknown
    >
    expect(parsed.note).toBe('订单 2137723410399944706 "x"')
    expect(parsed.id).toBe(4001)
  })

  it('负数与安全范围内的整数保持原样', () => {
    const parsed = parseJsonPreservingIds('{"a":-9007199254740991,"b":-2137723410399944706}') as Record<
      string,
      unknown
    >
    expect(parsed.a).toBe(-9007199254740991)
    expect(parsed.b).toBe('-2137723410399944706')
  })
})
