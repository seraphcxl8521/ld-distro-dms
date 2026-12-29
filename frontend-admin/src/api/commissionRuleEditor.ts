import type { EntityId } from './types'
import { tenantRequest } from './http'

/** 分润策略类型（对齐 CommissionStrategyType） */
export type CommissionStrategyType = 'MULTI_LEVEL_RATE' | 'TIER_DIFF' | 'HYBRID'

/** 分润计算模式（对齐 CalculationMode） */
export type CalculationMode = 'RATE_BPS' | 'FIXED_AMOUNT'

/** 覆盖规则维度（对齐 OverrideScopeType） */
export type OverrideScopeType = 'SKU' | 'CATEGORY'

/** 分润规则状态（对齐 RuleStatus） */
export type RuleStatus = 'ACTIVE' | 'INACTIVE'

/** 分润明细类型（对齐 CommissionType） */
export type CommissionType = 'DIRECT' | 'INDIRECT' | 'TIER_DIFF'

/**
 * 规则与覆盖配置载荷（对齐 RuleConfigPayload / RuleConfigRequest）
 * Map key 为层级深度（1..N）或分销商等级序号（tierLevel）；
 * 费率单位为整型万分比（bps，10000 = 100%），固定金额单位为整型分（cents）。
 */
export interface RuleConfigPayload {
  strategyType?: CommissionStrategyType | null
  calculationMode?: CalculationMode | null
  levelRates?: Record<string, number> | null
  tierDiffRates?: Record<string, number> | null
  levelFixedPerUnit?: Record<string, number> | null
  tierDiffFixedPerUnit?: Record<string, number> | null
}

/** 分润规则视图（对齐 CommissionRuleView） */
export interface CommissionRuleView {
  id: EntityId
  ruleName: string
  version: number
  strategyType: CommissionStrategyType
  ruleConfig: RuleConfigPayload
  isDefault: boolean
  status: RuleStatus
  createdAt: string
  updatedAt: string
}

/** SKU / 类目覆盖规则视图（对齐 CommissionRuleOverrideView） */
export interface CommissionRuleOverrideView {
  id: EntityId
  ruleId: EntityId
  scopeType: OverrideScopeType
  externalTargetId: string
  participate: boolean
  overrideConfig: RuleConfigPayload | null
  createdAt: string
  updatedAt: string
}

/** 分润规则详情视图（对齐 CommissionRuleDetailView） */
export interface CommissionRuleDetailView {
  rule: CommissionRuleView
  overrides: CommissionRuleOverrideView[]
}

/** 创建分润规则请求（对齐 CreateRuleRequest） */
export interface CreateRuleRequest {
  ruleName: string
  strategyType: CommissionStrategyType
  ruleConfig: RuleConfigPayload
  status?: RuleStatus
  isDefault?: boolean
}

/** 更新分润规则请求（对齐 UpdateRuleRequest） */
export interface UpdateRuleRequest {
  ruleName: string
  strategyType: CommissionStrategyType
  ruleConfig: RuleConfigPayload
}

/** 覆盖规则新建/更新请求（对齐 CreateOverrideRequest / UpdateOverrideRequest） */
export interface OverrideMutationRequest {
  scopeType: OverrideScopeType
  externalTargetId: string
  participate: boolean
  overrideConfig: RuleConfigPayload | null
}

/** 试算归因链节点（对齐 SimulateAttributionNodeRequest） */
export interface SimulateAttributionNodeRequest {
  distributorId: EntityId
  tierLevel: number
}

/** 规则试算请求（对齐 SimulateCommissionRequest） */
export interface SimulateCommissionRequest {
  externalSkuId?: string | null
  externalCategoryId?: string | null
  quantity: number
  commissionableAmountCents: number
  selfPurchase: boolean
  attributionChain: SimulateAttributionNodeRequest[]
}

/** 规则试算明细行（对齐 SimulateCommissionLineResponse） */
export interface SimulateCommissionLineResponse {
  orderId: EntityId
  orderItemId: EntityId
  beneficiaryDistributorId: EntityId
  commissionType: CommissionType
  depthLevel: number
  calculationMode: CalculationMode
  commissionableAmountCents: number
  rateBps: number
  commissionAmountCents: number
}

/** 规则试算响应（对齐 SimulateCommissionResponse） */
export interface SimulateCommissionResponse {
  lines: SimulateCommissionLineResponse[]
  totalCommissionCents: number
}

/** 租户基础配置快照中与分润相关的只读字段（对齐 TenantSettingSnapshot） */
export interface TenantCommissionSettingSnapshot {
  selfPurchaseCommission: boolean
  maxCommissionDepth: number
}

/** 查询分润规则详情（含下属覆盖规则列表） */
export function fetchCommissionRuleDetail(ruleId: EntityId | string): Promise<CommissionRuleDetailView> {
  return tenantRequest<CommissionRuleDetailView>({
    url: `/commission/rules/${ruleId}`,
    method: 'get',
  })
}

/** 创建分润规则 */
export function createCommissionRule(params: CreateRuleRequest): Promise<CommissionRuleDetailView> {
  return tenantRequest<CommissionRuleDetailView>({
    url: '/commission/rules',
    method: 'post',
    data: params,
  })
}

/** 原地更新分润规则（自动递增 version） */
export function updateCommissionRule(
  ruleId: EntityId | string,
  params: UpdateRuleRequest,
): Promise<CommissionRuleDetailView> {
  return tenantRequest<CommissionRuleDetailView>({
    url: `/commission/rules/${ruleId}`,
    method: 'put',
    data: params,
  })
}

/** 启用分润规则（默认同步设为唯一默认生效规则） */
export function activateCommissionRule(
  ruleId: EntityId | string,
  setDefault = true,
): Promise<CommissionRuleDetailView> {
  return tenantRequest<CommissionRuleDetailView>({
    url: `/commission/rules/${ruleId}/activate`,
    method: 'post',
    data: { setDefault },
  })
}

/** 停用分润规则 */
export function deactivateCommissionRule(ruleId: EntityId | string): Promise<CommissionRuleDetailView> {
  return tenantRequest<CommissionRuleDetailView>({
    url: `/commission/rules/${ruleId}/deactivate`,
    method: 'post',
  })
}

/** 查询指定规则下的 SKU / 类目覆盖列表 */
export function listRuleOverrides(ruleId: EntityId | string): Promise<CommissionRuleOverrideView[]> {
  return tenantRequest<CommissionRuleOverrideView[]>({
    url: `/commission/rules/${ruleId}/overrides`,
    method: 'get',
  })
}

/** 新增 SKU / 类目覆盖规则 */
export function createRuleOverride(
  ruleId: EntityId | string,
  params: OverrideMutationRequest,
): Promise<CommissionRuleOverrideView> {
  return tenantRequest<CommissionRuleOverrideView>({
    url: `/commission/rules/${ruleId}/overrides`,
    method: 'post',
    data: params,
  })
}

/** 更新 SKU / 类目覆盖规则 */
export function updateRuleOverride(
  ruleId: EntityId | string,
  overrideId: EntityId | string,
  params: OverrideMutationRequest,
): Promise<CommissionRuleOverrideView> {
  return tenantRequest<CommissionRuleOverrideView>({
    url: `/commission/rules/${ruleId}/overrides/${overrideId}`,
    method: 'put',
    data: params,
  })
}

/** 删除 SKU / 类目覆盖规则 */
export function deleteRuleOverride(ruleId: EntityId | string, overrideId: EntityId | string): Promise<void> {
  return tenantRequest<void>({
    url: `/commission/rules/${ruleId}/overrides/${overrideId}`,
    method: 'delete',
  })
}

/** 纯内存在线试算分润规则（不落库） */
export function simulateCommissionRule(
  ruleId: EntityId | string,
  params: SimulateCommissionRequest,
): Promise<SimulateCommissionResponse> {
  return tenantRequest<SimulateCommissionResponse>({
    url: `/commission/rules/${ruleId}/simulate`,
    method: 'post',
    data: params,
  })
}

/** 读取租户配置中的分润策略参数（仅具备 tenant:setting:read 权限时调用） */
export function fetchTenantCommissionSetting(): Promise<TenantCommissionSettingSnapshot> {
  return tenantRequest<TenantCommissionSettingSnapshot>({
    url: '/setting',
    method: 'get',
  })
}
