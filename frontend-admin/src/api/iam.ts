import { tenantRequest } from './http'
import type { PageQuery, PageResult, EntityId } from './types'

/** 租户运营账号状态（对齐 UserStatus） */
export type TenantUserStatus = 'ACTIVE' | 'DISABLED'

/** 角色简要引用（对齐 TenantRoleBriefView） */
export interface TenantRoleBriefView {
  id: EntityId
  roleCode: string
  roleName: string
}

/** 租户运营账号列表视图（对齐 TenantUserView，仅含脱敏手机号） */
export interface TenantUserView {
  id: EntityId
  username: string
  mobileMasked: string | null
  status: TenantUserStatus
  roles: TenantRoleBriefView[]
  createdAt: string
  updatedAt: string
}

/** 租户运营账号列表查询参数 */
export interface TenantUserQuery extends PageQuery {
  keyword?: string
  status?: TenantUserStatus
}

/** 新增租户运营账号请求 */
export interface CreateTenantUserParams {
  username: string
  password: string
  mobile?: string
  roleIds: EntityId[]
}

/** 更新租户运营账号请求：mobile 缺省保持原手机号，空字符串表示清空 */
export interface UpdateTenantUserParams {
  mobile?: string
  roleIds: EntityId[]
}

/** 权限点目录项（对齐 PermissionItemView） */
export interface PermissionItemView {
  code: string
  displayName: string
  group: string
}

/** 租户角色视图（对齐 TenantRoleView） */
export interface TenantRoleView {
  id: EntityId
  roleCode: string
  roleName: string
  permissionCodes: string[]
  createdAt: string
  updatedAt: string
}

/** 租户角色列表查询参数 */
export interface TenantRoleQuery extends PageQuery {
  keyword?: string
}

/** 创建角色请求 */
export interface CreateTenantRoleParams {
  roleCode: string
  roleName: string
  permissionCodes: string[]
}

/** 更新角色请求：角色编码不可修改 */
export interface UpdateTenantRoleParams {
  roleName: string
  permissionCodes: string[]
}

/** 租户端：分页查询租户运营账号 */
export function listTenantUsers(params: TenantUserQuery): Promise<PageResult<TenantUserView>> {
  return tenantRequest<PageResult<TenantUserView>>({ url: '/users', method: 'get', params })
}

/** 租户端：新增租户运营账号 */
export function createTenantUser(data: CreateTenantUserParams): Promise<{ id: EntityId }> {
  return tenantRequest<{ id: EntityId }>({ url: '/users', method: 'post', data })
}

/** 租户端：更新租户运营账号（手机号与角色） */
export function updateTenantUser(id: EntityId, data: UpdateTenantUserParams): Promise<void> {
  return tenantRequest<void>({ url: `/users/${id}`, method: 'put', data })
}

/** 租户端：启用 / 禁用租户运营账号 */
export function updateTenantUserStatus(id: EntityId, status: TenantUserStatus): Promise<void> {
  return tenantRequest<void>({ url: `/users/${id}/status`, method: 'patch', data: { status } })
}

/** 租户端：软删除租户运营账号 */
export function softDeleteTenantUser(id: EntityId): Promise<void> {
  return tenantRequest<void>({ url: `/users/${id}`, method: 'delete' })
}

/** 租户端：重置租户运营账号密码 */
export function resetTenantUserPassword(id: EntityId, newPassword: string): Promise<void> {
  return tenantRequest<void>({ url: `/users/${id}/reset-password`, method: 'post', data: { newPassword } })
}

/** 租户端：按需解密租户运营账号明文手机号（需 pii:decrypt 权限点） */
export async function decryptTenantUserMobile(id: EntityId): Promise<string> {
  const result = await tenantRequest<{ mobile: string }>({ url: `/users/${id}/mobile`, method: 'get' })
  return result.mobile
}

/** 租户端：权限点目录（后端动态下发） */
export function listPermissionCatalog(): Promise<PermissionItemView[]> {
  return tenantRequest<PermissionItemView[]>({ url: '/roles/permissions', method: 'get' })
}

/** 租户端：分页查询角色 */
export function listTenantRoles(params: TenantRoleQuery): Promise<PageResult<TenantRoleView>> {
  return tenantRequest<PageResult<TenantRoleView>>({ url: '/roles', method: 'get', params })
}

/** 租户端：新增角色 */
export function createTenantRole(data: CreateTenantRoleParams): Promise<{ id: EntityId }> {
  return tenantRequest<{ id: EntityId }>({ url: '/roles', method: 'post', data })
}

/** 租户端：更新角色名称与权限点 */
export function updateTenantRole(id: EntityId, data: UpdateTenantRoleParams): Promise<void> {
  return tenantRequest<void>({ url: `/roles/${id}`, method: 'put', data })
}

/** 租户端：软删除角色 */
export function softDeleteTenantRole(id: EntityId): Promise<void> {
  return tenantRequest<void>({ url: `/roles/${id}`, method: 'delete' })
}
