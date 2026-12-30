import { describe, expect, it, vi } from 'vitest'
import {
  formatGrantTime,
  grantDomainsLabel,
  grantOwnerLabel,
  grantStatusLabel,
  isTenantGrantAdmin,
  useAgentGrants,
  type AgentGrantRow,
  type AgentGrantsClient,
} from '../useAgentGrants'

function buildGrant(overrides: Partial<AgentGrantRow> = {}): AgentGrantRow {
  return {
    id: 42,
    clientId: 'client-dms',
    clientName: 'Claude Desktop',
    scopes: ['dms:l1:read'],
    resourceScopes: { domains: ['distributor', 'order'] },
    status: 'ACTIVE',
    createdAt: '2026-12-30 10:00:00',
    lastUsedAt: null,
    revokedAt: null,
    expiresAt: '2027-01-30 10:00:00',
    ...overrides,
  }
}

function createFakeClient(grants: AgentGrantRow[] = [buildGrant()]) {
  const fetchAgentGrants = vi.fn(async () => grants)
  const revokeAgentGrant = vi.fn(async (_grantId: number | string) => undefined)
  const client: AgentGrantsClient = { fetchAgentGrants, revokeAgentGrant }
  return { client, fetchAgentGrants, revokeAgentGrant }
}

describe('agent grants view logic', () => {
  it('loads grant list and renders labels for domains, status and time fields', async () => {
    const grant = buildGrant()
    const { client, fetchAgentGrants } = createFakeClient([grant])
    const notifyError = vi.fn()
    const state = useAgentGrants({ client, notifyError })

    await state.load()

    expect(fetchAgentGrants).toHaveBeenCalledTimes(1)
    expect(state.grants.value).toEqual([grant])
    expect(state.loading.value).toBe(false)
    expect(state.loadError.value).toBe('')
    expect(grantDomainsLabel(grant)).toBe('分销商、订单与售后')
    expect(grantStatusLabel(grant.status)).toBe('生效中')
    expect(formatGrantTime(grant.createdAt)).toBe('2026-12-30 10:00:00')
    expect(grantDomainsLabel(buildGrant({ resourceScopes: {} }))).toBe('-')
    expect(grantStatusLabel('REVOKED')).toBe('已撤销')
    expect(formatGrantTime(null)).toBe('-')
    expect(notifyError).not.toHaveBeenCalled()
  })

  it('asks for confirmation, revokes the grant and refreshes the list', async () => {
    const { client, fetchAgentGrants, revokeAgentGrant } = createFakeClient()
    const confirm = vi.fn(async (_message: string, _title: string) => undefined)
    const notifySuccess = vi.fn()
    const notifyError = vi.fn()
    const state = useAgentGrants({ client, confirm, notifySuccess, notifyError })

    await state.load()
    await state.revoke(state.grants.value[0])

    expect(confirm).toHaveBeenCalledWith(
      expect.stringContaining('Claude Desktop'),
      '撤销授权',
    )
    expect(revokeAgentGrant).toHaveBeenCalledWith(42)
    expect(notifySuccess).toHaveBeenCalledWith('授权已撤销')
    expect(fetchAgentGrants).toHaveBeenCalledTimes(2)
    expect(state.revokingId.value).toBeNull()
    expect(notifyError).not.toHaveBeenCalled()
  })

  it('does not revoke when the confirmation is cancelled', async () => {
    const { client, revokeAgentGrant } = createFakeClient()
    const confirm = vi.fn(async () => Promise.reject(new Error('cancel')))
    const notifySuccess = vi.fn()
    const state = useAgentGrants({ client, confirm, notifySuccess })

    await state.load()
    await state.revoke(state.grants.value[0])

    expect(revokeAgentGrant).not.toHaveBeenCalled()
    expect(notifySuccess).not.toHaveBeenCalled()
  })

  it('reports revoke errors without dropping the current list', async () => {
    const { client, revokeAgentGrant } = createFakeClient()
    revokeAgentGrant.mockRejectedValueOnce(new Error('网络异常'))
    const notifyError = vi.fn()
    const state = useAgentGrants({
      client,
      confirm: vi.fn(async () => undefined),
      notifyError,
    })

    await state.load()
    await state.revoke(state.grants.value[0])

    expect(notifyError).toHaveBeenCalledWith('网络异常')
    expect(state.grants.value).toHaveLength(1)
    expect(state.revokingId.value).toBeNull()
  })

  it('detects tenant administrator permissions for the owner column', () => {
    expect(isTenantGrantAdmin(['iam:user:read'])).toBe(true)
    expect(isTenantGrantAdmin(['iam:user:write'])).toBe(true)
    expect(isTenantGrantAdmin(['iam:user:write', 'order:read'])).toBe(true)
    expect(isTenantGrantAdmin(['order:read'])).toBe(false)
    expect(isTenantGrantAdmin([])).toBe(false)
  })

  it('renders owner account from optional fields and falls back to dash', () => {
    expect(grantOwnerLabel(buildGrant({ username: 'ops01', userId: 11 }))).toBe('ops01')
    expect(grantOwnerLabel(buildGrant({ userId: 11 }))).toBe('11')
    expect(grantOwnerLabel(buildGrant())).toBe('-')
  })
})
