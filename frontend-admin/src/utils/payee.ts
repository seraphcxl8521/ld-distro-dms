import type { PayeePlaintextView } from '@/api/withdrawal'

/** 将收款明文信息拼成一行展示文案（仅用于按需查看明文的内存展示） */
export function formatPayeePlaintext(view: PayeePlaintextView): string {
  const info = view.payeeInfo ?? {}
  if (view.payoutChannel === 'BANK') {
    const head = [info.bankName, info.cardNo].filter(Boolean).join(' ')
    return info.accountName ? `${head} (${info.accountName})` : head
  }
  const target = view.payoutChannel === 'ALIPAY' ? info.account : info.openId
  return info.realName ? `${target ?? ''} (${info.realName})` : (target ?? '')
}
