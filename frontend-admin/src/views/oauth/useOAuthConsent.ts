import { computed, ref } from 'vue'
import {
  agentDomainLabel,
  fetchConsentContext,
  isAllowedOAuthRedirect,
  submitAuthorizeDecision,
  type AgentOAuthClient,
  type AuthorizeDecisionRequest,
  type AuthorizeDecisionResponse,
  type ConsentContext,
  type ConsentContextQuery,
} from '@/api/agentOAuth'

export interface OAuthConsentRouteParams {
  clientId: string
  redirectUri: string
  scope: string
  state: string
  codeChallenge: string
  codeChallengeMethod: string
}

export function readOAuthConsentParams(query: Record<string, unknown>): OAuthConsentRouteParams {
  const value = (key: string) => {
    const raw = query[key]
    return typeof raw === 'string' ? raw : ''
  }
  return {
    clientId: value('client_id'),
    redirectUri: value('redirect_uri'),
    scope: value('scope'),
    state: value('state'),
    codeChallenge: value('code_challenge'),
    codeChallengeMethod: value('code_challenge_method'),
  }
}

export function buildTenantLoginTarget(fullPath: string): string {
  return `/tenant/login?redirect=${encodeURIComponent(fullPath)}`
}

export type OAuthConsentFeedbackType = 'error' | 'warning' | 'info' | 'success'

export interface OAuthConsentFeedback {
  type: OAuthConsentFeedbackType
  message: string
}

export type OAuthConsentClient = Pick<
  AgentOAuthClient,
  'fetchConsentContext' | 'submitAuthorizeDecision'
>

export interface UseOAuthConsentOptions {
  query: Record<string, unknown>
  fullPath: string
  tenantAuthenticated: boolean
  platformAuthenticated: boolean
  redirect: (target: string) => void
  client?: OAuthConsentClient
}

const DEFAULT_CLIENT: OAuthConsentClient = {
  fetchConsentContext,
  submitAuthorizeDecision,
}

/** OAuth 确认页业务域标签：优先后端下发的 option.label，缺失/等于原始 key 时回退本地字典 */
export function domainOptionLabel(value: string, backendLabel?: string): string {
  if (backendLabel && backendLabel !== value) return backendLabel
  return agentDomainLabel(value)
}

const DOMAIN_DIMENSION = 'domains'

export function useOAuthConsent(options: UseOAuthConsentOptions) {
  const client = options.client ?? DEFAULT_CLIENT
  const params = readOAuthConsentParams(options.query)

  const loading = ref(false)
  const submitting = ref<'' | 'approve' | 'deny'>('')
  const context = ref<ConsentContext | null>(null)
  const selectedDomains = ref<string[]>([])
  const feedback = ref<OAuthConsentFeedback | null>(null)
  const needsTenantLogin = ref(false)
  const loginTarget = buildTenantLoginTarget(options.fullPath)

  const domainOptions = computed(
    () => context.value?.resourceScopeOptions?.[DOMAIN_DIMENSION] ?? [],
  )
  const selectedLabels = computed(() => selectedDomains.value.map(agentDomainLabel))
  const canApprove = computed(
    () =>
      !loading.value &&
      submitting.value === '' &&
      context.value !== null &&
      selectedDomains.value.length > 0,
  )

  async function load() {
    feedback.value = null
    if (!options.tenantAuthenticated) {
      if (options.platformAuthenticated) {
        needsTenantLogin.value = true
        return
      }
      options.redirect(loginTarget)
      return
    }
    needsTenantLogin.value = false
    if (!params.clientId || !params.redirectUri) {
      context.value = null
      feedback.value = {
        type: 'error',
        message: '缺少必要的授权参数（client_id、redirect_uri），请从外部智能体应用重新发起授权。',
      }
      return
    }
    loading.value = true
    try {
      const query: ConsentContextQuery = {
        clientId: params.clientId,
        redirectUri: params.redirectUri,
      }
      if (params.scope) query.scope = params.scope
      if (params.state) query.state = params.state
      const data = await client.fetchConsentContext(query)
      context.value = data
      const available = new Set(
        (data.resourceScopeOptions?.[DOMAIN_DIMENSION] ?? []).map((option) => option.value),
      )
      selectedDomains.value = (data.defaultResourceScopes?.[DOMAIN_DIMENSION] ?? []).filter(
        (value) => available.has(value),
      )
    } catch (error) {
      context.value = null
      feedback.value = {
        type: 'error',
        message: error instanceof Error ? error.message : '加载授权信息失败，请稍后重试',
      }
    } finally {
      loading.value = false
    }
  }

  async function decide(approved: boolean) {
    if (!context.value || submitting.value !== '') return
    if (approved && selectedDomains.value.length === 0) {
      feedback.value = { type: 'warning', message: '请至少选择 1 个只读业务域后再同意授权。' }
      return
    }
    submitting.value = approved ? 'approve' : 'deny'
    feedback.value = null
    try {
      const request: AuthorizeDecisionRequest = {
        clientId: context.value.clientId || params.clientId,
        redirectUri: context.value.redirectUri || params.redirectUri,
        scope: params.scope || context.value.scopes.join(' '),
        state: context.value.state ?? (params.state || undefined),
        codeChallenge: params.codeChallenge,
        codeChallengeMethod: params.codeChallengeMethod,
        approved,
        resourceScopes: { [DOMAIN_DIMENSION]: approved ? [...selectedDomains.value] : [] },
      }
      const response: AuthorizeDecisionResponse =
        await client.submitAuthorizeDecision(request)
      if (response.redirectUrl) {
        if (!isAllowedOAuthRedirect(response.redirectUrl)) {
          feedback.value = { type: 'error', message: '服务端返回的回调地址不合法，已阻止跳转。' }
          return
        }
        options.redirect(response.redirectUrl)
        return
      }
      if (response.error) {
        feedback.value = {
          type: 'error',
          message: response.errorDescription || `授权未完成：${response.error}`,
        }
        return
      }
      if (approved) {
        feedback.value = {
          type: 'error',
          message: '授权已提交，但服务端未返回回调地址，请联系管理员。',
        }
      } else {
        feedback.value = { type: 'info', message: '已拒绝本次授权请求。' }
      }
    } catch (error) {
      feedback.value = {
        type: 'error',
        message: error instanceof Error ? error.message : '提交授权决定失败，请稍后重试',
      }
    } finally {
      submitting.value = ''
    }
  }

  return {
    params,
    loading,
    submitting,
    context,
    selectedDomains,
    domainOptions,
    selectedLabels,
    canApprove,
    feedback,
    needsTenantLogin,
    loginTarget,
    load,
    decide,
  }
}
