import { describe, expect, it } from 'vitest'
import { formatPayeePlaintext } from '../payee'

function view(
  payoutChannel: 'WECHAT' | 'ALIPAY' | 'BANK',
  payeeInfo: Record<string, string | null | undefined>,
) {
  return {
    withdrawalId: 1,
    withdrawNo: 'WD1',
    payoutChannel,
    payeeInfo,
  }
}

describe('formatPayeePlaintext', () => {
  it('formats bank payee', () => {
    expect(
      formatPayeePlaintext(
        view('BANK', {
          bankName: '工商银行',
          cardNo: '6225880000001002',
          accountName: '张三',
        }),
      ),
    ).toBe('工商银行 6225880000001002 (张三)')
  })

  it('formats alipay payee', () => {
    expect(
      formatPayeePlaintext(view('ALIPAY', { account: 'a@example.com', realName: '李四' })),
    ).toBe('a@example.com (李四)')
  })

  it('formats wechat payee', () => {
    expect(formatPayeePlaintext(view('WECHAT', { openId: 'open-1', realName: '王五' }))).toBe(
      'open-1 (王五)',
    )
  })

  it('omits name when missing', () => {
    expect(formatPayeePlaintext(view('WECHAT', { openId: 'open-1' }))).toBe('open-1')
    expect(
      formatPayeePlaintext(view('BANK', { bankName: '工商银行', cardNo: '6225880000001002' })),
    ).toBe('工商银行 6225880000001002')
  })
})
