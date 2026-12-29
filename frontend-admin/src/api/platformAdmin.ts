import type { AccountStatus, PlatformAdminView } from './auth'
import { platformRequest } from './http'
import type { PageQuery, PageResult, EntityId } from './types'

/** 平台管理员分页查询参数（对齐 PlatformAdminController#list） */
export interface PlatformAdminQuery extends PageQuery {
  keyword?: string
  status?: AccountStatus
}

/** 新建平台管理员请求（对齐 CreatePlatformAdminRequest） */
export interface CreatePlatformAdminParams {
  username: string
  password: string
  mobile?: string
}

/** 平台端：分页查询平台管理员 */
export function fetchPlatformAdmins(params: PlatformAdminQuery): Promise<PageResult<PlatformAdminView>> {
  return platformRequest<PageResult<PlatformAdminView>>({ url: '/admins', method: 'get', params })
}

/** 平台端：新建平台管理员 */
export function createPlatformAdmin(params: CreatePlatformAdminParams): Promise<PlatformAdminView> {
  return platformRequest<PlatformAdminView>({ url: '/admins', method: 'post', data: params })
}

/** 平台端：启用或禁用平台管理员 */
export function updatePlatformAdminStatus(id: EntityId, status: AccountStatus): Promise<PlatformAdminView> {
  return platformRequest<PlatformAdminView>({ url: `/admins/${id}/status`, method: 'patch', data: { status } })
}

/** 平台端：软删除平台管理员 */
export function deletePlatformAdmin(id: EntityId): Promise<void> {
  return platformRequest<void>({ url: `/admins/${id}`, method: 'delete' })
}
