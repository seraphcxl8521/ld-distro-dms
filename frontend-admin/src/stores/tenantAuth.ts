import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import {
  tenantChangePassword,
  tenantFetchMe,
  tenantLogin,
  tenantLogout,
  type ChangePasswordParams,
  type TenantCurrentUserView,
  type TenantLoginParams,
} from '@/api/auth'
import {
  AUTH_SESSION_CLEARED_EVENT,
  readStoredToken,
  removeStoredToken,
  writeStoredToken,
  type AuthSessionClearedDetail,
} from '@/api/http'

/** 租户端会话 Store：仅读写 dms_tenant_token，与平台端完全隔离 */
export const useTenantAuthStore = defineStore('tenantAuth', () => {
  const token = ref<string | null>(readStoredToken('tenant'))
  const user = ref<TenantCurrentUserView | null>(null)
  const permissions = ref<string[]>([])
  const roles = ref<string[]>([])

  const isAuthenticated = computed(() => Boolean(token.value))

  function setToken(next: string | null) {
    token.value = next
    if (next) {
      writeStoredToken('tenant', next)
    } else {
      removeStoredToken('tenant')
    }
  }

  function applyUser(view: TenantCurrentUserView) {
    user.value = view
    permissions.value = view.permissions ?? []
    roles.value = view.roles ?? []
  }

  function clearSession() {
    setToken(null)
    user.value = null
    permissions.value = []
    roles.value = []
  }

  async function login(params: TenantLoginParams) {
    const result = await tenantLogin(params)
    setToken(result.token)
    permissions.value = result.permissions ?? []
    roles.value = result.roles ?? []
    try {
      await fetchMe()
    } catch (error) {
      clearSession()
      throw error
    }
    return result
  }

  async function fetchMe() {
    const view = await tenantFetchMe()
    applyUser(view)
    return view
  }

  async function logout() {
    try {
      if (token.value) {
        await tenantLogout()
      }
    } catch {
      // 退出接口失败不阻塞本地清理
    } finally {
      clearSession()
    }
  }

  async function changePassword(params: ChangePasswordParams) {
    await tenantChangePassword(params)
    // 后端改密后会踢出该账号全部会话，本地同步清理
    clearSession()
  }

  if (typeof window !== 'undefined') {
    window.addEventListener(AUTH_SESSION_CLEARED_EVENT, (event) => {
      const detail = (event as CustomEvent<AuthSessionClearedDetail>).detail
      if (detail?.channel === 'tenant') {
        token.value = null
        user.value = null
        permissions.value = []
        roles.value = []
      }
    })
  }

  return {
    token,
    user,
    permissions,
    roles,
    isAuthenticated,
    setToken,
    clearSession,
    login,
    fetchMe,
    logout,
    changePassword,
  }
})
