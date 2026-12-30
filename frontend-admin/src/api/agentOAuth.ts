import {
  createAgentOAuthClient,
  type AgentGrantView,
  type AgentOAuthClient,
  type AuthorizeDecisionRequest,
  type AuthorizeDecisionResponse,
  type ConsentContext,
  type ConsentContextQuery,
} from '@cxl-ai/ai-assistant-core'

export type {
  AgentGrantView,
  AgentOAuthClient,
  AuthorizeDecisionRequest,
  AuthorizeDecisionResponse,
  ConsentContext,
  ConsentContextQuery,
}

/** 外部智能体 5 个只读业务域中文标签，供授权确认页与「已授权 AI 应用」页复用 */
export const AGENT_DOMAIN_LABELS: Record<string, string> = {
  distributor: '分销商',
  order: '订单',
  commission: '分润',
  settlement: '结算',
  system: '系统',
}

export function agentDomainLabel(domain: string): string {
  return AGENT_DOMAIN_LABELS[domain] ?? domain
}

/** 只读 Scope 中文说明 */
export const AGENT_SCOPE_LABELS: Record<string, string> = {
  'dms:l1:read': 'L1 只读洞察',
}

export function agentScopeLabel(scope: string): string {
  return AGENT_SCOPE_LABELS[scope] ?? scope
}

/** 仅注入租户端 Token；租户上下文只来自 Token-Session，严禁透传 X-Tenant-Id */
export function createDmsAgentOAuthHeaders(): Record<string, string> {
  let token: string | null = null
  try {
    token = localStorage.getItem('dms_tenant_token')
  } catch {
    token = null
  }
  return token ? { Authorization: `Bearer ${token}` } : {}
}

/** 服务端返回的回调地址只允许 http/https，防止开放重定向与脚本协议 */
export function isAllowedOAuthRedirect(url: string): boolean {
  try {
    const parsed = new URL(url)
    return parsed.protocol === 'https:' || parsed.protocol === 'http:'
  } catch {
    return false
  }
}

const client = createAgentOAuthClient({
  getHeaders: () => createDmsAgentOAuthHeaders(),
  fetchImpl: (input, init) => globalThis.fetch(input, init),
})

export function fetchConsentContext(query: ConsentContextQuery): Promise<ConsentContext> {
  return client.fetchConsentContext(query)
}

export function submitAuthorizeDecision(
  request: AuthorizeDecisionRequest,
): Promise<AuthorizeDecisionResponse> {
  return client.submitAuthorizeDecision(request)
}

export function fetchAgentGrants(): Promise<AgentGrantView[]> {
  return client.listGrants()
}

export function revokeAgentGrant(grantId: number | string): Promise<void> {
  return client.revokeGrant(grantId).then(() => undefined)
}
