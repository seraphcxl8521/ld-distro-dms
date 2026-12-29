import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'

vi.mock('@/api/auth', () => ({
  platformLogin: vi.fn(),
  platformFetchMe: vi.fn(),
  platformLogout: vi.fn(async () => undefined),
  platformChangePassword: vi.fn(),
  tenantLogin: vi.fn(),
  tenantFetchMe: vi.fn(),
  tenantLogout: vi.fn(async () => undefined),
  tenantChangePassword: vi.fn(),
}))

import { usePlatformAuthStore } from '@/stores/platformAuth'
import { useTenantAuthStore } from '@/stores/tenantAuth'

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

describe('平台端与租户端会话隔离', () => {
  beforeEach(() => {
    vi.stubGlobal('localStorage', createLocalStorageMock())
    setActivePinia(createPinia())
  })

  it('两端 Token 使用独立 Key 存储', () => {
    const platform = usePlatformAuthStore()
    const tenant = useTenantAuthStore()

    platform.setToken('platform-token')
    tenant.setToken('tenant-token')

    expect(localStorage.getItem('dms_platform_token')).toBe('platform-token')
    expect(localStorage.getItem('dms_tenant_token')).toBe('tenant-token')
  })

  it('登出平台端不影响租户端会话', async () => {
    const platform = usePlatformAuthStore()
    const tenant = useTenantAuthStore()
    platform.setToken('platform-token')
    tenant.setToken('tenant-token')

    await platform.logout()

    expect(platform.isAuthenticated).toBe(false)
    expect(localStorage.getItem('dms_platform_token')).toBeNull()
    expect(tenant.token).toBe('tenant-token')
    expect(tenant.isAuthenticated).toBe(true)
    expect(localStorage.getItem('dms_tenant_token')).toBe('tenant-token')
  })

  it('登出租户端不影响平台端会话', async () => {
    const platform = usePlatformAuthStore()
    const tenant = useTenantAuthStore()
    platform.setToken('platform-token')
    tenant.setToken('tenant-token')

    await tenant.logout()

    expect(tenant.isAuthenticated).toBe(false)
    expect(localStorage.getItem('dms_tenant_token')).toBeNull()
    expect(platform.token).toBe('platform-token')
    expect(platform.isAuthenticated).toBe(true)
    expect(localStorage.getItem('dms_platform_token')).toBe('platform-token')
  })
})
