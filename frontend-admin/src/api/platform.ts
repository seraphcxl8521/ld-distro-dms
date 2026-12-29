import { platformRequest } from './http'
import type { PageQuery, PageResult, EntityId } from './types'

/** 租户状态（对齐 TenantStatus） */
export type TenantStatus = 'ACTIVE' | 'SUSPENDED'

/** 平台端租户详情视图（对齐 TenantDetailView） */
export interface TenantDetailView {
  id: EntityId
  tenantCode: string
  tenantName: string
  status: TenantStatus
  contactName: string | null
  contactPhoneMasked: string | null
  createdAt: string
  updatedAt: string
}

/** 租户原子开通结果（对齐 TenantProvisionResult） */
export interface TenantProvisionResult {
  tenantId: EntityId
  tenantCode: string
  tenantName: string
  adminUserId: EntityId
  adminUsername: string
}

/** 租户业务配置快照（对齐 TenantSettingSnapshot，金额单位分，费率单位万分比） */
export interface TenantSettingSnapshot {
  tenantId: EntityId
  autoApproveDistributor: boolean
  selfPurchaseCommission: boolean
  settlementWindowDays: number
  maxCommissionDepth: number
  withdrawMinAmount: number
  withdrawFeeRateBps: number
  withdrawAutoApproveLimit: number
}

/** 租户业务配置全量覆盖请求（对齐 TenantSettingRequest） */
export type TenantSettingRequest = Omit<TenantSettingSnapshot, 'tenantId'>

/** 开通租户请求（对齐 CreateTenantRequest） */
export interface CreateTenantRequest {
  tenantCode: string
  tenantName: string
  contactName?: string
  contactPhone?: string
  adminUsername: string
  adminPassword: string
  adminMobile?: string
  initialSetting?: TenantSettingRequest
}

/** 更新租户基础信息请求（对齐 UpdateTenantRequest，tenantCode 不可修改） */
export interface UpdateTenantRequest {
  tenantName: string
  contactName?: string
  contactPhone?: string
}

/** 租户启停请求（对齐 UpdateTenantStatusRequest） */
export interface UpdateTenantStatusRequest {
  status: TenantStatus
}

/** 重置租户管理员密码请求（对齐 ResetPasswordRequest） */
export interface ResetPasswordRequest {
  newPassword: string
}

/** 强制踢出结果 */
export interface ForceKickoutResult {
  kickedCount: number
}

/** 租户列表查询参数 */
export interface TenantListQuery extends PageQuery {
  keyword?: string
  status?: TenantStatus
}

/** 平台端：租户分页列表 */
export function listTenants(params: TenantListQuery): Promise<PageResult<TenantDetailView>> {
  return platformRequest<PageResult<TenantDetailView>>({ url: '/tenants', method: 'get', params })
}

/** 平台端：租户详情 */
export function getTenantDetail(id: EntityId): Promise<TenantDetailView> {
  return platformRequest<TenantDetailView>({ url: `/tenants/${id}`, method: 'get' })
}

/** 平台端：开通租户并初始化租户管理员 */
export function createTenant(data: CreateTenantRequest): Promise<TenantProvisionResult> {
  return platformRequest<TenantProvisionResult>({ url: '/tenants', method: 'post', data })
}

/** 平台端：更新租户基础信息 */
export function updateTenant(id: EntityId, data: UpdateTenantRequest): Promise<TenantDetailView> {
  return platformRequest<TenantDetailView>({ url: `/tenants/${id}`, method: 'put', data })
}

/** 平台端：启停租户 */
export function updateTenantStatus(id: EntityId, data: UpdateTenantStatusRequest): Promise<TenantDetailView> {
  return platformRequest<TenantDetailView>({ url: `/tenants/${id}/status`, method: 'patch', data })
}

/** 平台端：读取租户业务配置快照 */
export function getTenantSetting(id: EntityId): Promise<TenantSettingSnapshot> {
  return platformRequest<TenantSettingSnapshot>({ url: `/tenants/${id}/setting`, method: 'get' })
}

/** 平台端：全量覆盖租户业务配置 */
export function updateTenantSetting(id: EntityId, data: TenantSettingRequest): Promise<TenantSettingSnapshot> {
  return platformRequest<TenantSettingSnapshot>({ url: `/tenants/${id}/setting`, method: 'put', data })
}

/** 平台端：重置指定租户管理员密码 */
export function resetTenantAdminPassword(
  id: EntityId,
  userId: EntityId,
  data: ResetPasswordRequest,
): Promise<void> {
  return platformRequest<void>({
    url: `/tenants/${id}/admins/${userId}/reset-password`,
    method: 'post',
    data,
  })
}

/** 平台端：强制踢出该租户下所有在线会话 */
export function forceKickoutTenant(id: EntityId): Promise<ForceKickoutResult> {
  return platformRequest<ForceKickoutResult>({ url: `/tenants/${id}/force-kickout`, method: 'post' })
}
