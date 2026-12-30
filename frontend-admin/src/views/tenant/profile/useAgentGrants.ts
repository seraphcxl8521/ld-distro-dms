import { ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  agentDomainLabel,
  fetchAgentGrants,
  revokeAgentGrant,
  type AgentGrantView,
} from '@/api/agentOAuth'
import { hasAnyPermission } from '@/utils/permission'

/** 后端 GrantView 暂未返回所有者字段，管理员视角按可选字段兼容展示 */
export interface AgentGrantRow extends AgentGrantView {
  userId?: number | string | null
  username?: string | null
}

export const TENANT_GRANT_ADMIN_PERMISSIONS = ['iam:user:read', 'iam:user:write'] as const

export function isTenantGrantAdmin(permissions: readonly string[]): boolean {
  return hasAnyPermission(permissions, [...TENANT_GRANT_ADMIN_PERMISSIONS])
}

export function grantStatusLabel(status: string): string {
  if (status === 'ACTIVE') return '生效中'
  if (status === 'REVOKED') return '已撤销'
  return status
}

export function grantDomainsLabel(grant: AgentGrantView): string {
  const domains = grant.resourceScopes?.domains ?? []
  if (domains.length === 0) return '-'
  return domains.map(agentDomainLabel).join('、')
}

// shortcut: backend GrantView has no owner field yet, admin column falls back to '-', upgrade when backend exposes ownerUserId/username
export function grantOwnerLabel(grant: AgentGrantRow): string {
  if (grant.username) return grant.username
  if (grant.userId !== undefined && grant.userId !== null && grant.userId !== '') {
    return String(grant.userId)
  }
  return '-'
}

export function formatGrantTime(value: string | null | undefined): string {
  if (!value) return '-'
  return value.replace('T', ' ').replace(/\.\d+.*$/, '')
}

export interface AgentGrantsClient {
  fetchAgentGrants: () => Promise<AgentGrantRow[]>
  revokeAgentGrant: (grantId: number | string) => Promise<void>
}

export interface UseAgentGrantsOptions {
  client?: AgentGrantsClient
  confirm?: (message: string, title: string) => Promise<void>
  notifySuccess?: (message: string) => void
  notifyError?: (message: string) => void
}

const DEFAULT_CLIENT: AgentGrantsClient = {
  fetchAgentGrants,
  revokeAgentGrant,
}

function defaultConfirm(message: string, title: string): Promise<void> {
  return ElMessageBox.confirm(message, title, {
    type: 'warning',
    confirmButtonText: '撤销授权',
    cancelButtonText: '取消',
  }).then(() => undefined)
}

export function useAgentGrants(options: UseAgentGrantsOptions = {}) {
  const client = options.client ?? DEFAULT_CLIENT
  const confirm = options.confirm ?? defaultConfirm
  const notifySuccess = options.notifySuccess ?? ((message: string) => ElMessage.success(message))
  const notifyError = options.notifyError ?? ((message: string) => ElMessage.error(message))

  const grants = ref<AgentGrantRow[]>([])
  const loading = ref(false)
  const loadError = ref('')
  const revokingId = ref<number | string | null>(null)

  async function load() {
    loading.value = true
    loadError.value = ''
    try {
      grants.value = await client.fetchAgentGrants()
    } catch (error) {
      grants.value = []
      loadError.value = error instanceof Error ? error.message : '加载已授权 AI 应用失败'
      notifyError(loadError.value)
    } finally {
      loading.value = false
    }
  }

  async function revoke(row: AgentGrantRow) {
    try {
      await confirm(
        `确认撤销「${row.clientName}」的授权吗？撤销后该应用持有的访问令牌与刷新令牌将立即失效。`,
        '撤销授权',
      )
    } catch {
      return
    }
    revokingId.value = row.id
    try {
      await client.revokeAgentGrant(row.id)
      notifySuccess('授权已撤销')
      await load()
    } catch (error) {
      notifyError(error instanceof Error ? error.message : '撤销授权失败，请稍后重试')
    } finally {
      revokingId.value = null
    }
  }

  return { grants, loading, loadError, revokingId, load, revoke }
}
