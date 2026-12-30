import type { EntityId } from './types'
import { platformRequest, tenantRequest } from './http'

/** 账号状态 */
export type AccountStatus = 'ACTIVE' | 'DISABLED'

/** 平台端登录请求 */
export interface PlatformLoginParams {
  username: string
  password: string
}

/** 平台端登录结果（对齐 PlatformLoginResult） */
export interface PlatformLoginResult {
  token: string
  userId: EntityId
  username: string
}

/** 平台管理员脱敏视图（对齐 PlatformAdminView） */
export interface PlatformAdminView {
  id: EntityId
  username: string
  mobileMasked: string
  status: AccountStatus
  createdAt: string
}

/** 租户端登录请求 */
export interface TenantLoginParams {
  tenantCode: string
  username: string
  password: string
}

/** 租户端登录结果（对齐 TenantLoginResult） */
export interface TenantLoginResult {
  token: string
  tenantId: EntityId
  tenantCode: string
  userId: EntityId
  username: string
  roles: string[]
  permissions: string[]
}

/** 租户端当前登录账号视图（对齐 TenantCurrentUserView） */
export interface TenantCurrentUserView {
  tenantId: EntityId
  userId: EntityId
  username: string
  mobileMasked: string
  status: AccountStatus
  roles: string[]
  permissions: string[]
  tenantName: string | null
  tenantLogoUrl: string | null
  tenantThemeColor: string | null
}

/** 修改密码请求（平台端与租户端字段一致） */
export interface ChangePasswordParams {
  oldPassword: string
  newPassword: string
}

/** 平台端：登录 */
export function platformLogin(params: PlatformLoginParams): Promise<PlatformLoginResult> {
  return platformRequest<PlatformLoginResult>({ url: '/auth/login', method: 'post', data: params })
}

/** 平台端：退出登录 */
export function platformLogout(): Promise<void> {
  return platformRequest<void>({ url: '/auth/logout', method: 'post' })
}

/** 平台端：当前登录管理员 */
export function platformFetchMe(): Promise<PlatformAdminView> {
  return platformRequest<PlatformAdminView>({ url: '/auth/me', method: 'get' })
}

/** 平台端：修改当前账号密码 */
export function platformChangePassword(params: ChangePasswordParams): Promise<void> {
  return platformRequest<void>({ url: '/auth/change-password', method: 'post', data: params })
}

/** 租户端：登录 */
export function tenantLogin(params: TenantLoginParams): Promise<TenantLoginResult> {
  return tenantRequest<TenantLoginResult>({ url: '/auth/login', method: 'post', data: params })
}

/** 租户端：退出登录 */
export function tenantLogout(): Promise<void> {
  return tenantRequest<void>({ url: '/auth/logout', method: 'post' })
}

/** 租户端：当前登录账号与权限 */
export function tenantFetchMe(): Promise<TenantCurrentUserView> {
  return tenantRequest<TenantCurrentUserView>({ url: '/auth/me', method: 'get' })
}

/** 租户端：修改当前账号密码 */
export function tenantChangePassword(params: ChangePasswordParams): Promise<void> {
  return tenantRequest<void>({ url: '/auth/change-password', method: 'post', data: params })
}
