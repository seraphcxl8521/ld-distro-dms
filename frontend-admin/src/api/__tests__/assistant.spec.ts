import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createDmsAssistantClient, createDmsAssistantHeaders } from '../assistant'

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

describe('dms assistant channel headers', () => {
  beforeEach(() => {
    vi.stubGlobal('localStorage', createLocalStorageMock())
  })

  it('reads only the token of the requested channel and never includes X-Tenant-Id', () => {
    localStorage.setItem('dms_tenant_token', 'tenant-token')
    localStorage.setItem('dms_platform_token', 'platform-token')

    const tenantHeaders = createDmsAssistantHeaders('tenant')
    expect(tenantHeaders).toEqual({ Authorization: 'Bearer tenant-token' })
    expect(Object.keys(tenantHeaders).map((key) => key.toLowerCase())).not.toContain('x-tenant-id')

    const platformHeaders = createDmsAssistantHeaders('platform')
    expect(platformHeaders).toEqual({ Authorization: 'Bearer platform-token' })
    expect(Object.keys(platformHeaders).map((key) => key.toLowerCase())).not.toContain('x-tenant-id')
  })

  it('returns no authorization header when the channel token is missing', () => {
    localStorage.setItem('dms_tenant_token', 'tenant-token')
    expect(createDmsAssistantHeaders('platform')).toEqual({})
  })

  it('switches token when the active channel changes between platform and tenant', async () => {
    localStorage.setItem('dms_tenant_token', 'tenant-token')
    localStorage.setItem('dms_platform_token', 'platform-token')
    let channel: 'tenant' | 'platform' = 'tenant'
    const fetchMock = vi.fn(async (_input: RequestInfo | URL, _init?: RequestInit) =>
      jsonResponse({ questions: [], mode: 'offline', currentPath: '/tenant/workbench' }),
    )
    // 测试通过 stubGlobal 注入 fetch，验证真实客户端的请求头注入
    vi.stubGlobal('fetch', fetchMock)
    const client = createDmsAssistantClient(() => channel)
    try {
      await client.fetchSuggestions('/tenant/workbench')
      channel = 'platform'
      await client.fetchSuggestions('/platform/tenants')
    } finally {
      vi.unstubAllGlobals()
    }

    const firstHeaders = fetchMock.mock.calls[0][1]?.headers as Record<string, string>
    const secondHeaders = fetchMock.mock.calls[1][1]?.headers as Record<string, string>
    expect(firstHeaders.Authorization).toBe('Bearer tenant-token')
    expect(secondHeaders.Authorization).toBe('Bearer platform-token')
    expect(Object.keys(firstHeaders).map((key) => key.toLowerCase())).not.toContain('x-tenant-id')
    expect(Object.keys(secondHeaders).map((key) => key.toLowerCase())).not.toContain('x-tenant-id')
  })
})
