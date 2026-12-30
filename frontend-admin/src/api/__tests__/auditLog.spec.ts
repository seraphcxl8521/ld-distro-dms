import { describe, expect, it } from 'vitest'
import {
  AUDIT_CHANNEL_LABELS,
  AUDIT_CHANNEL_OPTIONS,
  auditChannelLabel,
  type AuditLogQuery,
} from '../auditLog'

describe('audit log channel filter', () => {
  it('offers the agent channel option with Chinese label', () => {
    expect(AUDIT_CHANNEL_OPTIONS).toContainEqual({ label: '外部智能体', value: 'agent' })
    expect(AUDIT_CHANNEL_OPTIONS.map((item) => item.value)).toEqual([
      'tenant',
      'distributor',
      'agent',
    ])
  })

  it('maps agent channel labels for list rendering and keeps unknown fallback', () => {
    expect(AUDIT_CHANNEL_LABELS.agent).toBe('外部智能体')
    expect(auditChannelLabel('agent')).toBe('外部智能体')
    expect(auditChannelLabel('tenant')).toBe('租户后台')
    expect(auditChannelLabel('custom')).toBe('custom')
  })

  it('passes selected agent channel through as the query filter', () => {
    const query: AuditLogQuery = {
      channel: AUDIT_CHANNEL_OPTIONS.find((item) => item.label === '外部智能体')?.value,
      pageNo: 1,
      pageSize: 20,
    }
    expect(query.channel).toBe('agent')
  })
})
