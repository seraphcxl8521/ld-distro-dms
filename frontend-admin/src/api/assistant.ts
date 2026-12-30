import { createAssistantClient, type AssistantClient } from '@cxl-ai/ai-assistant-core'
import type { AuthChannel } from './http'

const TOKEN_KEYS: Record<AuthChannel, string> = {
  tenant: 'dms_tenant_token',
  platform: 'dms_platform_token',
}

/**
 * 按通道读取对应 Token 作为助手请求头；严禁透传 X-Tenant-Id，租户上下文只来自 Token-Session。
 */
export function createDmsAssistantHeaders(channel: AuthChannel): Record<string, string> {
  let token: string | null = null
  try {
    token = localStorage.getItem(TOKEN_KEYS[channel])
  } catch {
    token = null
  }
  return token ? { Authorization: `Bearer ${token}` } : {}
}

export function createDmsAssistantClient(getChannel: () => AuthChannel): AssistantClient {
  return createAssistantClient({
    getHeaders: () => createDmsAssistantHeaders(getChannel()),
  })
}
