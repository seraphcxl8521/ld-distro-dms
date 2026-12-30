import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  AGENT_DOMAIN_LABELS,
  agentDomainLabel,
  agentScopeLabel,
  createDmsAgentOAuthHeaders,
  fetchAgentGrants,
  fetchConsentContext,
  isAllowedOAuthRedirect,
  revokeAgentGrant,
  submitAuthorizeDecision,
} from '../agentOAuth'

function createLocalStorageMock(): Storage {
  const store = new Map<string, string>()
  return {
    get length() {
      return store.size
    },
    clear: () => store.clear(),
    getItem: (key: string) => store.get(key) ?? null,
    key: (index: number) => Array.from(store.keys())[index] ?? null,
    removeItem: (key: string) => {
      store.delete(key)
    },
    setItem: (key: string, value: string) => {
      store.set(key, String(value))
    },
  }
}

function jsonResponse(data: unknown): Response {
  return new Response(JSON.stringify({ code: 0, message: 'OK', data }), { status: 200 })
}

describe('agent oauth api', () => {
  beforeEach(() => {
    vi.stubGlobal('localStorage', createLocalStorageMock())
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('exports Chinese labels matching backend DmsAgentDomains for the five read-only domains', () => {
    expect(AGENT_DOMAIN_LABELS).toEqual({
      distributor: '分销商',
      order: '订单与售后',
      commission: '分润',
      settlement: '结算与提现',
      system: '系统与集成',
    })
    expect(agentDomainLabel('distributor')).toBe('分销商')
    expect(agentDomainLabel('order')).toBe('订单与售后')
    expect(agentDomainLabel('settlement')).toBe('结算与提现')
    expect(agentDomainLabel('system')).toBe('系统与集成')
    expect(agentDomainLabel('other')).toBe('other')
    expect(agentScopeLabel('dms:l1:read')).toBe('L1 只读洞察')
  })

  it('injects only the tenant token and never X-Tenant-Id', () => {
    localStorage.setItem('dms_tenant_token', 'tenant-token')
    localStorage.setItem('dms_platform_token', 'platform-token')

    const headers = createDmsAgentOAuthHeaders()
    expect(headers).toEqual({ Authorization: 'Bearer tenant-token' })
    expect(Object.keys(headers).map((key) => key.toLowerCase())).not.toContain('x-tenant-id')

    localStorage.removeItem('dms_tenant_token')
    expect(createDmsAgentOAuthHeaders()).toEqual({})
  })

  it('fetches consent context with encoded oauth query parameters', async () => {
    localStorage.setItem('dms_tenant_token', 'tenant-token')
    const fetchMock = vi.fn(async (_input: RequestInfo | URL, _init?: RequestInit): Promise<Response> =>
      jsonResponse({
        clientId: 'client-1',
        clientName: 'Claude Desktop',
        workspaceName: '领克分销',
        scopes: ['dms:l1:read'],
        resourceScopeOptions: { domains: [] },
        defaultResourceScopes: { domains: [] },
        state: 'xyz',
        redirectUri: 'http://127.0.0.1:9000/callback',
      }),
    )
    vi.stubGlobal('fetch', fetchMock)

    const context = await fetchConsentContext({
      clientId: 'client-1',
      redirectUri: 'http://127.0.0.1:9000/callback',
      scope: 'dms:l1:read',
      state: 'xyz',
    })

    expect(context.clientName).toBe('Claude Desktop')
    const [url, init] = fetchMock.mock.calls[0]
    const parsed = new URL(String(url), 'http://localhost')
    expect(parsed.pathname).toBe('/api/agent/oauth/consent-context')
    expect(parsed.searchParams.get('clientId')).toBe('client-1')
    expect(parsed.searchParams.get('redirectUri')).toBe('http://127.0.0.1:9000/callback')
    expect(parsed.searchParams.get('scope')).toBe('dms:l1:read')
    expect(parsed.searchParams.get('state')).toBe('xyz')
    const headers = init?.headers as Record<string, string>
    expect(headers.Authorization).toBe('Bearer tenant-token')
    expect(Object.keys(headers).map((key) => key.toLowerCase())).not.toContain('x-tenant-id')
  })

  it('posts authorize decision to /oauth/authorize/decision', async () => {
    const fetchMock = vi.fn(async (_input: RequestInfo | URL, _init?: RequestInit): Promise<Response> =>
      jsonResponse({
        approved: true,
        redirectUrl: 'http://127.0.0.1:9000/callback?code=1',
        code: '1',
        state: 'xyz',
        error: null,
        errorDescription: null,
      }),
    )
    vi.stubGlobal('fetch', fetchMock)
    const payload = {
      clientId: 'client-1',
      redirectUri: 'http://127.0.0.1:9000/callback',
      scope: 'dms:l1:read',
      state: 'xyz',
      codeChallenge: 'challenge',
      codeChallengeMethod: 'S256',
      approved: true,
      resourceScopes: { domains: ['order'] },
    }

    await submitAuthorizeDecision(payload)

    const [url, init] = fetchMock.mock.calls[0]
    expect(url).toBe('/oauth/authorize/decision')
    expect(init?.method).toBe('POST')
    expect(JSON.parse(String(init?.body))).toEqual(payload)
  })

  it('lists and revokes grants through the agent endpoints', async () => {
    const fetchMock = vi.fn(
      async (_input: RequestInfo | URL, _init?: RequestInit): Promise<Response> => jsonResponse([]),
    )
    vi.stubGlobal('fetch', fetchMock)

    await fetchAgentGrants()
    await revokeAgentGrant(42)

    expect(fetchMock.mock.calls[0][0]).toBe('/api/agent/grants')
    expect(fetchMock.mock.calls[1][0]).toBe('/api/agent/grants/42/revoke')
    expect(fetchMock.mock.calls[1][1]?.method).toBe('POST')
  })

  it('preserves 19-digit snowflake grant IDs from raw JSON numbers through list and revoke', async () => {
    const rawBody =
      '{"code":0,"message":"ok","data":[{"id":2138183355545260034,"clientId":"client-dms","clientName":"Claude Desktop","scopes":["dms:l1:read"],"resourceScopes":{"domains":["order"]},"status":"ACTIVE","createdAt":"2026-12-30 10:00:00","lastUsedAt":null,"revokedAt":null,"expiresAt":null}]}'
    const fetchMock = vi.fn(
      async (_input: RequestInfo | URL, _init?: RequestInit): Promise<Response> =>
        new Response(rawBody, {
          status: 200,
          headers: { 'Content-Type': 'application/json; charset=utf-8' },
        }),
    )
    vi.stubGlobal('fetch', fetchMock)

    const grants = await fetchAgentGrants()
    expect(grants).toHaveLength(1)
    expect(grants[0].id).toBe('2138183355545260034')

    await revokeAgentGrant(grants[0].id)
    expect(fetchMock.mock.calls[1][0]).toBe('/api/agent/grants/2138183355545260034/revoke')
    expect(fetchMock.mock.calls[1][1]?.method).toBe('POST')
  })

  it('preserves grant ID when the backend returns it as a JSON string', async () => {
    const fetchMock = vi.fn(
      async (_input: RequestInfo | URL, _init?: RequestInit): Promise<Response> =>
        new Response(
          '{"code":0,"message":"ok","data":[{"id":"2138183355545260034","clientId":"client-dms","clientName":"Claude Desktop","scopes":["dms:l1:read"],"resourceScopes":{"domains":["order"]},"status":"ACTIVE","createdAt":null,"lastUsedAt":null,"revokedAt":null,"expiresAt":null}]}',
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        ),
    )
    vi.stubGlobal('fetch', fetchMock)

    const grants = await fetchAgentGrants()
    expect(grants[0].id).toBe('2138183355545260034')

    await revokeAgentGrant(grants[0].id)
    expect(fetchMock.mock.calls[1][0]).toBe('/api/agent/grants/2138183355545260034/revoke')
    expect(fetchMock.mock.calls[1][1]?.method).toBe('POST')
  })

  it('keeps HTTP status and headers when rebuilding JSON error responses', async () => {
    const fetchMock = vi.fn(
      async (_input: RequestInfo | URL, _init?: RequestInit): Promise<Response> =>
        new Response('{"code":500,"message":"boom","data":{"id":2138183355545260034}}', {
          status: 500,
          headers: { 'Content-Type': 'application/json', 'X-Trace-Id': 'trace-1' },
        }),
    )
    vi.stubGlobal('fetch', fetchMock)

    await expect(fetchAgentGrants()).rejects.toMatchObject({ status: 500, message: 'boom' })
  })

  it('allows only http and https callback redirects', () => {
    expect(isAllowedOAuthRedirect('http://127.0.0.1:9000/callback?code=1')).toBe(true)
    expect(isAllowedOAuthRedirect('https://agent.example.com/callback')).toBe(true)
    expect(isAllowedOAuthRedirect('javascript:alert(1)')).toBe(false)
    expect(isAllowedOAuthRedirect('data:text/html,hello')).toBe(false)
    expect(isAllowedOAuthRedirect('/tenant/workbench')).toBe(false)
  })
})
