import axios, { type AxiosInstance, type AxiosRequestConfig, type AxiosResponse } from 'axios'
import { ElMessage } from 'element-plus'
import {
  ExportRequestError,
  parseContentDispositionFilename,
  parseExportError,
  parseRetryAfter,
  triggerBlobDownload,
  type ExportErrorInfo,
} from '@/utils/download'
import { parseJsonPreservingIds } from '@/utils/json'
import type { ApiResponse } from './types'

/** 双通道标识：平台端与租户端各自独立会话 */
export type AuthChannel = 'platform' | 'tenant'

interface ChannelConfig {
  baseURL: string
  tokenKey: string
  loginPath: string
}

const CHANNEL_CONFIG: Record<AuthChannel, ChannelConfig> = {
  platform: {
    baseURL: '/api/platform/v1',
    tokenKey: 'dms_platform_token',
    loginPath: '/platform/login',
  },
  tenant: {
    baseURL: '/api/tenant/v1',
    tokenKey: 'dms_tenant_token',
    loginPath: '/tenant/login',
  },
}

/** 同类提示防抖窗口（毫秒） */
const MESSAGE_DEBOUNCE_MS = 1500

/** 会话被强制清理时广播的事件名，供认证 Store 同步内存状态 */
export const AUTH_SESSION_CLEARED_EVENT = 'dms:auth-session-cleared'

export interface AuthSessionClearedDetail {
  channel: AuthChannel
}

/** 结构化接口错误：统一携带业务码、HTTP 状态与 traceId */
export class ApiError extends Error {
  readonly code: number
  readonly httpStatus: number
  readonly traceId?: string | null

  constructor(options: { code: number; message: string; httpStatus: number; traceId?: string | null }) {
    super(options.message)
    this.name = 'ApiError'
    this.code = options.code
    this.httpStatus = options.httpStatus
    this.traceId = options.traceId
  }
}

function readStoredToken(channel: AuthChannel): string | null {
  try {
    return localStorage.getItem(CHANNEL_CONFIG[channel].tokenKey)
  } catch {
    return null
  }
}

function writeStoredToken(channel: AuthChannel, token: string): void {
  try {
    localStorage.setItem(CHANNEL_CONFIG[channel].tokenKey, token)
  } catch {
    // 存储不可用时仅保留内存态会话
  }
}

function removeStoredToken(channel: AuthChannel): void {
  try {
    localStorage.removeItem(CHANNEL_CONFIG[channel].tokenKey)
  } catch {
    // 忽略存储不可用
  }
}

function createClient(channel: AuthChannel): AxiosInstance {
  const client = axios.create({
    baseURL: CHANNEL_CONFIG[channel].baseURL,
    timeout: 15_000,
    headers: { 'Content-Type': 'application/json' },
    // 4xx/5xx 统一在业务层解包，保证错误体解析与全局拦截走同一条路径
    validateStatus: () => true,
    // 雪花 ID 超出 JS 安全整数范围，解析时保留为字符串避免精度丢失（如提现单号详情 404）
    transformResponse: (data: unknown) => {
      if (typeof data !== 'string') return data
      if (!data.trim()) return data
      try {
        return parseJsonPreservingIds(data)
      } catch {
        return data
      }
    },
  })

  client.interceptors.request.use((config) => {
    // 租户上下文只允许来自 Token-Session，严禁透传 X-Tenant-Id
    config.headers.delete('X-Tenant-Id')
    const token = readStoredToken(channel)
    if (token) {
      config.headers.set('Authorization', `Bearer ${token}`)
    }
    return config
  })

  return client
}

const clients: Record<AuthChannel, AxiosInstance> = {
  platform: createClient('platform'),
  tenant: createClient('tenant'),
}

const lastMessageAt = new Map<string, number>()

function notify(key: string, content: string, type: 'error' | 'warning' = 'error'): void {
  const now = Date.now()
  const last = lastMessageAt.get(key) ?? 0
  if (now - last < MESSAGE_DEBOUNCE_MS) return
  lastMessageAt.set(key, now)
  if (type === 'warning') {
    ElMessage.warning(content)
  } else {
    ElMessage.error(content)
  }
}

function clearChannelSession(channel: AuthChannel): void {
  removeStoredToken(channel)
  if (typeof window !== 'undefined') {
    const detail: AuthSessionClearedDetail = { channel }
    window.dispatchEvent(new CustomEvent<AuthSessionClearedDetail>(AUTH_SESSION_CLEARED_EVENT, { detail }))
  }
}

async function redirectToLogin(channel: AuthChannel): Promise<void> {
  if (typeof window === 'undefined') return
  const loginPath = CHANNEL_CONFIG[channel].loginPath
  const current = `${window.location.pathname}${window.location.search}${window.location.hash}`
  if (window.location.pathname === loginPath) return
  try {
    const { default: router } = await import('@/router')
    await router.replace({ path: loginPath, query: { redirect: current } })
  } catch {
    try {
      window.location.assign(`${loginPath}?redirect=${encodeURIComponent(current)}`)
    } catch {
      // 路由与地址跳转均不可用时仅保留提示
    }
  }
}

interface ErrorBody {
  code?: number
  message?: string
  traceId?: string | null
}

function normalizeBody(data: unknown): ErrorBody {
  if (typeof data === 'string') {
    try {
      return normalizeBody(JSON.parse(data))
    } catch {
      return {}
    }
  }
  if (data && typeof data === 'object') {
    return data as ErrorBody
  }
  return {}
}

/**
 * 全局中断态处理：
 * - 401：清理当前通道 Token、防抖提示并携带 redirect 跳回对应登录页；
 * - 40302 / 40305：清理当前通道会话、提示原因并跳回登录页；
 * - 普通 403：保持会话，仅提示无权限。
 */
function handleAuthFailure(channel: AuthChannel, httpStatus: number, body: ErrorBody): void {
  if (httpStatus === 401) {
    clearChannelSession(channel)
    notify(`401:${channel}`, body.message || '登录已失效，请重新登录', 'warning')
    void redirectToLogin(channel)
    return
  }
  if (httpStatus === 403 && (body.code === 40302 || body.code === 40305)) {
    clearChannelSession(channel)
    notify(`session:${channel}`, body.message || '当前会话已失效，请重新登录', 'error')
    void redirectToLogin(channel)
    return
  }
  if (httpStatus === 403) {
    notify(`403:${channel}`, body.message || '无权限执行该操作', 'error')
  }
}

function getHeader(response: AxiosResponse, name: string): string | undefined {
  const value = response.headers[name.toLowerCase()] ?? response.headers[name]
  if (value === undefined || value === null) return undefined
  return Array.isArray(value) ? value.join(', ') : String(value)
}

function toNetworkError(error: unknown): never {
  if (error instanceof ApiError) throw error
  if (axios.isAxiosError(error)) {
    const timedOut = error.code === 'ECONNABORTED'
    throw new ApiError({
      code: -1,
      message: timedOut ? '请求超时，请稍后重试' : '网络异常，请检查网络连接',
      httpStatus: error.response?.status ?? 0,
    })
  }
  throw error
}

async function request<T>(channel: AuthChannel, config: AxiosRequestConfig): Promise<T> {
  let response: AxiosResponse<ApiResponse<T>>
  try {
    response = await clients[channel].request<ApiResponse<T>>(config)
  } catch (error) {
    return toNetworkError(error)
  }

  const body = response.data
  if (response.status >= 200 && response.status < 300 && body && body.code === 0) {
    return body.data
  }

  const code = typeof body?.code === 'number' ? body.code : response.status
  const errorMessage = body?.message || `请求失败（HTTP ${response.status}）`
  const traceId = body?.traceId ?? getHeader(response, 'X-Trace-Id')
  handleAuthFailure(channel, response.status, { code, message: errorMessage, traceId })
  throw new ApiError({ code, message: errorMessage, httpStatus: response.status, traceId })
}

export function platformRequest<T>(config: AxiosRequestConfig): Promise<T> {
  return request<T>('platform', config)
}

export function tenantRequest<T>(config: AxiosRequestConfig): Promise<T> {
  return request<T>('tenant', config)
}

/** 受控 CSV 导出查询参数 */
export type ExportQueryParams = Record<string, string | number | boolean | null | undefined>

async function readErrorPayload(data: unknown): Promise<unknown> {
  if (typeof Blob !== 'undefined' && data instanceof Blob) {
    return data.text()
  }
  return data
}

/**
 * 受控 CSV 导出：按通道鉴权请求二进制流，text/csv 触发浏览器下载；
 * JSON 错误解析 42219 / 42900 与 Retry-After 后抛出结构化错误。
 */
export async function exportCsvBlob(
  channel: AuthChannel,
  url: string,
  params?: ExportQueryParams,
): Promise<void> {
  let response: AxiosResponse<Blob>
  try {
    response = await clients[channel].request<Blob>({
      url,
      method: 'get',
      params,
      responseType: 'blob',
      headers: { Accept: 'text/csv, application/json' },
    })
  } catch (error) {
    return toNetworkError(error)
  }

  const contentType = (getHeader(response, 'Content-Type') ?? '').toLowerCase()
  if (response.status >= 200 && response.status < 300 && contentType.includes('text/csv')) {
    const filename = parseContentDispositionFilename(getHeader(response, 'Content-Disposition')) ?? 'export.csv'
    triggerBlobDownload(response.data, filename)
    return
  }

  const payload = await readErrorPayload(response.data)
  const body = normalizeBody(payload)
  const info: ExportErrorInfo = parseExportError(payload)
  const code = info.code ?? (typeof body.code === 'number' ? body.code : response.status)
  const errorMessage = info.message || body.message || `导出失败（HTTP ${response.status}）`
  const retryAfter = parseRetryAfter(getHeader(response, 'Retry-After'))

  handleAuthFailure(channel, response.status, { code, message: errorMessage, traceId: body.traceId })
  throw new ExportRequestError({ ...info, code, message: errorMessage }, retryAfter)
}

export { readStoredToken, writeStoredToken, removeStoredToken }
