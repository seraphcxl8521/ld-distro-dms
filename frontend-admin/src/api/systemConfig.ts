import type { EntityId } from './types'
import { tenantRequest } from './http'

/** 外部渠道类型（对齐 ChannelType） */
export type ChannelType = 'MALL_WEBHOOK' | 'PAYOUT_WECHAT' | 'PAYOUT_ALIPAY' | 'PAYOUT_BANK'

/** 外部渠道状态（对齐 ChannelStatus） */
export type ChannelStatus = 'ACTIVE' | 'INACTIVE'

/** 外部渠道类型下拉选项 */
export const CHANNEL_TYPE_OPTIONS: { value: ChannelType; label: string }[] = [
  { value: 'MALL_WEBHOOK', label: '商城回调（MALL_WEBHOOK）' },
  { value: 'PAYOUT_WECHAT', label: '微信打款（PAYOUT_WECHAT）' },
  { value: 'PAYOUT_ALIPAY', label: '支付宝打款（PAYOUT_ALIPAY）' },
  { value: 'PAYOUT_BANK', label: '银行卡打款（PAYOUT_BANK）' },
]

/** 租户业务配置快照（对齐 TenantSettingSnapshot；金额单位分，费率单位万分比） */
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

/** 更新租户业务配置请求（对齐 UpdateSettingRequest） */
export interface UpdateTenantSettingRequest {
  autoApproveDistributor: boolean
  selfPurchaseCommission: boolean
  settlementWindowDays: number
  maxCommissionDepth: number
  withdrawMinAmount: number
  withdrawFeeRateBps: number
  withdrawAutoApproveLimit: number
}

/** 租户品牌外观（对齐 TenantBrandingView） */
export interface TenantBrandingView {
  tenantId: EntityId
  tenantName: string
  logoUrl: string | null
  themeColor: string | null
}

/** 更新租户品牌外观请求（对齐 UpdateTenantBrandingRequest） */
export interface UpdateTenantBrandingRequest {
  tenantName: string
  logoUrl: string | null
  themeColor: string | null
}

/** 渠道配置视图（对齐 ChannelConfigView，不含任何明文或密文 Secret） */
export interface ChannelConfigView {
  id: EntityId
  channelType: ChannelType
  channelCode: string
  appKey: string | null
  secretConfigured: boolean
  extraConfigJson: string | null
  status: ChannelStatus
  createdAt: string
  updatedAt: string
}

/** 渠道创建/轮换结果（对齐 ChannelSecretCreatedView；仅 MALL_WEBHOOK 返回一次性明文 plainSecret） */
export interface ChannelSecretCreatedView {
  channel: ChannelConfigView
  plainSecret: string | null
}

/** 新建外部渠道请求（对齐 CreateIntegrationChannelRequest） */
export interface CreateChannelRequest {
  channelType: ChannelType
  channelCode: string
  appKey?: string
  secret?: string
  extraConfigJson?: string
}

/** 编辑外部渠道请求（对齐 UpdateIntegrationChannelRequest） */
export interface UpdateChannelRequest {
  appKey?: string
  secret?: string
  extraConfigJson?: string
}

/** 外部渠道列表筛选参数 */
export interface ChannelListQuery {
  channelType?: ChannelType
  status?: ChannelStatus
}

/** 租户端：获取当前业务配置 */
export function fetchTenantSetting(): Promise<TenantSettingSnapshot> {
  return tenantRequest<TenantSettingSnapshot>({ url: '/setting', method: 'get' })
}

/** 租户端：更新当前业务配置 */
export function updateTenantSetting(params: UpdateTenantSettingRequest): Promise<TenantSettingSnapshot> {
  return tenantRequest<TenantSettingSnapshot>({ url: '/setting', method: 'put', data: params })
}

/** 租户端：获取当前品牌外观 */
export function fetchTenantBranding(): Promise<TenantBrandingView> {
  return tenantRequest<TenantBrandingView>({ url: '/setting/branding', method: 'get' })
}

/** 租户端：更新当前品牌外观 */
export function updateTenantBranding(params: UpdateTenantBrandingRequest): Promise<TenantBrandingView> {
  return tenantRequest<TenantBrandingView>({ url: '/setting/branding', method: 'put', data: params })
}

/** 租户端：外部渠道列表（不分页） */
export function listChannels(query: ChannelListQuery = {}): Promise<ChannelConfigView[]> {
  const params: Record<string, string> = {}
  if (query.channelType) params.channelType = query.channelType
  if (query.status) params.status = query.status
  return tenantRequest<ChannelConfigView[]>({ url: '/integration/channels', method: 'get', params })
}

/** 租户端：新建外部渠道 */
export function createChannel(params: CreateChannelRequest): Promise<ChannelSecretCreatedView> {
  return tenantRequest<ChannelSecretCreatedView>({ url: '/integration/channels', method: 'post', data: params })
}

/** 租户端：编辑外部渠道 */
export function updateChannel(id: EntityId, params: UpdateChannelRequest): Promise<ChannelConfigView> {
  return tenantRequest<ChannelConfigView>({ url: `/integration/channels/${id}`, method: 'put', data: params })
}

/** 租户端：启停外部渠道 */
export function updateChannelStatus(id: EntityId, status: ChannelStatus): Promise<ChannelConfigView> {
  return tenantRequest<ChannelConfigView>({
    url: `/integration/channels/${id}/status`,
    method: 'patch',
    data: { status },
  })
}

/** 租户端：轮换商城回调渠道密钥（返回一次性明文 plainSecret） */
export function rotateChannelSecret(id: EntityId): Promise<ChannelSecretCreatedView> {
  return tenantRequest<ChannelSecretCreatedView>({
    url: `/integration/channels/${id}/rotate-secret`,
    method: 'post',
  })
}

/** 租户端：删除外部渠道（后端软删除） */
export function deleteChannel(id: EntityId): Promise<void> {
  return tenantRequest<void>({ url: `/integration/channels/${id}`, method: 'delete' })
}
