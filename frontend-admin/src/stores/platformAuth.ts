import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import {
  platformChangePassword,
  platformFetchMe,
  platformLogin,
  platformLogout,
  type ChangePasswordParams,
  type PlatformAdminView,
  type PlatformLoginParams,
} from '@/api/auth'
import {
  AUTH_SESSION_CLEARED_EVENT,
  readStoredToken,
  removeStoredToken,
  writeStoredToken,
  type AuthSessionClearedDetail,
} from '@/api/http'
import { applyTenantTitle, clearTenantTheme } from '@/utils/theme'

/** 平台端会话 Store：仅读写 dms_platform_token，与租户端完全隔离 */
export const usePlatformAuthStore = defineStore('platformAuth', () => {
  const token = ref<string | null>(readStoredToken('platform'))
  const admin = ref<PlatformAdminView | null>(null)

  const isAuthenticated = computed(() => Boolean(token.value))

  function setToken(next: string | null) {
    token.value = next
    if (next) {
      writeStoredToken('platform', next)
    } else {
      removeStoredToken('platform')
    }
  }

  function clearSession() {
    setToken(null)
    admin.value = null
  }

  async function login(params: PlatformLoginParams) {
    const result = await platformLogin(params)
    setToken(result.token)
    try {
      await fetchMe()
    } catch (error) {
      clearSession()
      throw error
    }
    return result
  }

  async function fetchMe() {
    const view = await platformFetchMe()
    admin.value = view
    clearTenantTheme()
    applyTenantTitle(null, 'DMS 平台端')
    return view
  }

  async function logout() {
    try {
      if (token.value) {
        await platformLogout()
      }
    } catch {
      // 退出接口失败不阻塞本地清理
    } finally {
      clearSession()
    }
  }

  async function changePassword(params: ChangePasswordParams) {
    await platformChangePassword(params)
    // 后端改密后会踢出该账号全部会话，本地同步清理
    clearSession()
  }

  if (typeof window !== 'undefined') {
    window.addEventListener(AUTH_SESSION_CLEARED_EVENT, (event) => {
      const detail = (event as CustomEvent<AuthSessionClearedDetail>).detail
      if (detail?.channel === 'platform') {
        token.value = null
        admin.value = null
      }
    })
  }

  return { token, admin, isAuthenticated, setToken, clearSession, login, fetchMe, logout, changePassword }
})
