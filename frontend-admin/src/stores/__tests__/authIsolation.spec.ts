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

function createDocumentMock() {
  const props = new Map<string, string>()
  return {
    title: '',
    documentElement: {
      dataset: {} as Record<string, string>,
      style: {
        setProperty: (name: string, value: string) => {
          props.set(name, value)
        },
        getPropertyValue: (name: string) => props.get(name) ?? '',
        removeProperty: (name: string) => {
          props.delete(name)
        },
      },
    },
  }
}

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
    vi.stubGlobal('document', createDocumentMock())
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

  it('租户品牌外观应用到主题与标题，清理会话后恢复默认', () => {
    const tenant = useTenantAuthStore()
    tenant.setToken('tenant-token')
    tenant.applyBranding({
      tenantName: '领克汽车示范4S店',
      tenantLogoUrl: '/tenant-logos/tenant-1.svg',
      tenantThemeColor: '#0f766e',
    })

    expect(document.documentElement.style.getPropertyValue('--el-color-primary')).toBe('#0f766e')
    expect(document.title).toBe('领克汽车示范4S店 · DMS')

    tenant.clearSession()
    expect(document.documentElement.style.getPropertyValue('--el-color-primary')).toBe('')
    expect(document.title).toBe('DMS 运营后台')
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
