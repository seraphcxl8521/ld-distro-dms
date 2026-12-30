import { describe, expect, it, vi } from 'vitest'
import type {
  AuthorizeDecisionRequest,
  AuthorizeDecisionResponse,
  ConsentContext,
  ConsentContextQuery,
} from '@/api/agentOAuth'
import {
  domainOptionLabel,
  useOAuthConsent,
  type OAuthConsentClient,
  type UseOAuthConsentOptions,
} from '../useOAuthConsent'

const QUERY = {
  client_id: 'client-dms',
  redirect_uri: 'http://127.0.0.1:9000/callback',
  scope: 'dms:l1:read',
  state: 'state-1',
  code_challenge: 'challenge-1',
  code_challenge_method: 'S256',
}

const FULL_PATH = `/oauth/consent?client_id=client-dms&redirect_uri=${encodeURIComponent(
  'http://127.0.0.1:9000/callback',
)}&scope=dms%3Al1%3Aread&state=state-1&code_challenge=challenge-1&code_challenge_method=S256`

function buildContext(overrides: Partial<ConsentContext> = {}): ConsentContext {
  return {
    clientId: 'client-dms',
    clientName: 'Claude Desktop',
    workspaceName: '领克分销',
    scopes: ['dms:l1:read'],
    resourceScopeOptions: {
      domains: [
        { dimension: 'domains', value: 'distributor', label: '分销商' },
        { dimension: 'domains', value: 'order', label: '订单与售后' },
        { dimension: 'domains', value: 'commission', label: '分润' },
        { dimension: 'domains', value: 'settlement', label: '结算与提现' },
        { dimension: 'domains', value: 'system', label: '系统与集成' },
      ],
    },
    defaultResourceScopes: { domains: ['distributor', 'order', 'unavailable'] },
    state: 'state-1',
    redirectUri: 'http://127.0.0.1:9000/callback',
    ...overrides,
  }
}

function createFakeClient(
  options: {
    context?: ConsentContext
    decision?: AuthorizeDecisionResponse
  } = {},
) {
  const context = options.context ?? buildContext()
  const decision: AuthorizeDecisionResponse = options.decision ?? {
    approved: true,
    redirectUrl: 'http://127.0.0.1:9000/callback?code=code-1&state=state-1',
    code: 'code-1',
    state: 'state-1',
    error: null,
    errorDescription: null,
  }
  const fetchConsentContext = vi.fn(async (_query: ConsentContextQuery) => context)
  const submitAuthorizeDecision = vi.fn(async (_request: AuthorizeDecisionRequest) => decision)
  const client: OAuthConsentClient = { fetchConsentContext, submitAuthorizeDecision }
  return { client, fetchConsentContext, submitAuthorizeDecision }
}

function baseOptions(overrides: Partial<UseOAuthConsentOptions> = {}): UseOAuthConsentOptions {
  return {
    query: QUERY,
    fullPath: FULL_PATH,
    tenantAuthenticated: true,
    platformAuthenticated: false,
    redirect: vi.fn(),
    ...overrides,
  }
}

describe('oauth consent view logic', () => {
  it('prefers backend option labels and falls back to unified domain labels', () => {
    expect(domainOptionLabel('order', '订单与售后')).toBe('订单与售后')
    expect(domainOptionLabel('order', '后端自定义标签')).toBe('后端自定义标签')
    expect(domainOptionLabel('order', '')).toBe('订单与售后')
    expect(domainOptionLabel('order', 'order')).toBe('订单与售后')
    expect(domainOptionLabel('unknown', '')).toBe('unknown')
    expect(domainOptionLabel('distributor', '分销商')).toBe('分销商')
    expect(domainOptionLabel('commission', '')).toBe('分润')
    expect(domainOptionLabel('settlement', '')).toBe('结算与提现')
    expect(domainOptionLabel('system', '')).toBe('系统与集成')
  })

  it('loads consent context and selects default resource domains', async () => {
    const { client, fetchConsentContext } = createFakeClient()
    const redirect = vi.fn()
    const consent = useOAuthConsent(baseOptions({ client, redirect }))

    await consent.load()

    expect(fetchConsentContext).toHaveBeenCalledWith({
      clientId: 'client-dms',
      redirectUri: 'http://127.0.0.1:9000/callback',
      scope: 'dms:l1:read',
      state: 'state-1',
    })
    expect(consent.context.value?.clientName).toBe('Claude Desktop')
    expect(consent.context.value?.workspaceName).toBe('领克分销')
    expect(consent.domainOptions.value).toHaveLength(5)
    expect(consent.selectedDomains.value).toEqual(['distributor', 'order'])
    expect(consent.loading.value).toBe(false)
    expect(consent.canApprove.value).toBe(true)
    expect(redirect).not.toHaveBeenCalled()
  })

  it('submits only the remaining domains after unchecking and redirects to callback', async () => {
    const { client, submitAuthorizeDecision } = createFakeClient()
    const redirect = vi.fn()
    const consent = useOAuthConsent(baseOptions({ client, redirect }))

    await consent.load()
    consent.selectedDomains.value = ['order']
    await consent.decide(true)

    expect(submitAuthorizeDecision).toHaveBeenCalledWith({
      clientId: 'client-dms',
      redirectUri: 'http://127.0.0.1:9000/callback',
      scope: 'dms:l1:read',
      state: 'state-1',
      codeChallenge: 'challenge-1',
      codeChallengeMethod: 'S256',
      approved: true,
      resourceScopes: { domains: ['order'] },
    })
    expect(redirect).toHaveBeenCalledWith('http://127.0.0.1:9000/callback?code=code-1&state=state-1')
    expect(consent.feedback.value).toBeNull()
  })

  it('blocks approval when no domain is selected', async () => {
    const { client, submitAuthorizeDecision } = createFakeClient()
    const consent = useOAuthConsent(baseOptions({ client }))

    await consent.load()
    consent.selectedDomains.value = []
    expect(consent.canApprove.value).toBe(false)

    await consent.decide(true)

    expect(submitAuthorizeDecision).not.toHaveBeenCalled()
    expect(consent.feedback.value?.type).toBe('warning')
  })

  it('denies authorization and redirects to the access_denied callback', async () => {
    const { client, submitAuthorizeDecision } = createFakeClient({
      decision: {
        approved: false,
        redirectUrl: 'http://127.0.0.1:9000/callback?error=access_denied&state=state-1',
        code: null,
        state: 'state-1',
        error: 'access_denied',
        errorDescription: 'User denied the authorization request',
      },
    })
    const redirect = vi.fn()
    const consent = useOAuthConsent(baseOptions({ client, redirect }))

    await consent.load()
    await consent.decide(false)

    expect(submitAuthorizeDecision).toHaveBeenCalledWith(
      expect.objectContaining({
        approved: false,
        resourceScopes: { domains: [] },
      }),
    )
    expect(redirect).toHaveBeenCalledWith(
      'http://127.0.0.1:9000/callback?error=access_denied&state=state-1',
    )
  })

  it('blocks unsafe redirect URLs returned by the server', async () => {
    const { client } = createFakeClient({
      decision: {
        approved: true,
        redirectUrl: 'javascript:alert(1)',
        code: 'code-1',
        state: 'state-1',
        error: null,
        errorDescription: null,
      },
    })
    const redirect = vi.fn()
    const consent = useOAuthConsent(baseOptions({ client, redirect }))

    await consent.load()
    await consent.decide(true)

    expect(redirect).not.toHaveBeenCalled()
    expect(consent.feedback.value?.type).toBe('error')
  })

  it('redirects sso-less visitors to tenant login with the full consent path', async () => {
    const { client, fetchConsentContext } = createFakeClient()
    const redirect = vi.fn()
    const consent = useOAuthConsent(
      baseOptions({ client, redirect, tenantAuthenticated: false, platformAuthenticated: false }),
    )

    await consent.load()

    expect(fetchConsentContext).not.toHaveBeenCalled()
    expect(redirect).toHaveBeenCalledWith(`/tenant/login?redirect=${encodeURIComponent(FULL_PATH)}`)
    expect(consent.loginTarget).toBe(`/tenant/login?redirect=${encodeURIComponent(FULL_PATH)}`)
  })

  it('asks platform-only visitors to log in with a tenant account instead of using platform token', async () => {
    const { client, fetchConsentContext } = createFakeClient()
    const redirect = vi.fn()
    const consent = useOAuthConsent(
      baseOptions({ client, redirect, tenantAuthenticated: false, platformAuthenticated: true }),
    )

    await consent.load()

    expect(fetchConsentContext).not.toHaveBeenCalled()
    expect(redirect).not.toHaveBeenCalled()
    expect(consent.needsTenantLogin.value).toBe(true)
    expect(consent.loginTarget).toBe(`/tenant/login?redirect=${encodeURIComponent(FULL_PATH)}`)
  })
})
