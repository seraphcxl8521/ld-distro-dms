import { tenantRequest } from './http'
import type { PageResult, EntityId } from './types'

/** 分润规则状态：ACTIVE=生效，INACTIVE=停用 */
export type RuleStatus = 'ACTIVE' | 'INACTIVE'

/** 分润策略类型：多级比例、等级极差、混合 */
export type CommissionStrategyType = 'MULTI_LEVEL_RATE' | 'TIER_DIFF' | 'HYBRID'

/** 计算模式：万分比费率、按件固定金额（分） */
export type CalculationMode = 'RATE_BPS' | 'FIXED_AMOUNT'

/** 规则配置载荷（对齐 RuleConfigPayload，Map key 为层级深度或等级序号的字符串形式） */
export interface RuleConfigPayload {
  strategyType: CommissionStrategyType
  calculationMode: CalculationMode
  levelRates: Record<string, number>
  tierDiffRates: Record<string, number>
  levelFixedPerUnit: Record<string, number>
  tierDiffFixedPerUnit: Record<string, number>
}

/** 分润规则列表视图（对齐 CommissionRuleView） */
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

/** 分润规则列表查询参数（对齐 TenantCommissionController.listRules） */
export interface CommissionRuleListQuery {
  status?: RuleStatus
  pageNo?: number
  pageSize?: number
}

/** 分润规则启用结果视图（对齐 CommissionRuleDetailView，仅使用 rule 字段） */
export interface CommissionRuleDetailView {
  rule: CommissionRuleView
  overrides: unknown[]
}

/** 租户端：分页查询分润规则 */
export function listCommissionRules(
  query: CommissionRuleListQuery = {},
): Promise<PageResult<CommissionRuleView>> {
  return tenantRequest<PageResult<CommissionRuleView>>({
    url: '/commission/rules',
    method: 'get',
    params: query,
  })
}

/** 租户端：启用分润规则（未传 setDefault 时后端默认设为默认规则） */
export function activateCommissionRule(
  ruleId: EntityId,
  setDefault?: boolean,
): Promise<CommissionRuleDetailView> {
  return tenantRequest<CommissionRuleDetailView>({
    url: `/commission/rules/${ruleId}/activate`,
    method: 'post',
    data: setDefault === undefined ? undefined : { setDefault },
  })
}

/** 租户端：停用分润规则 */
export function deactivateCommissionRule(ruleId: EntityId): Promise<CommissionRuleDetailView> {
  return tenantRequest<CommissionRuleDetailView>({
    url: `/commission/rules/${ruleId}/deactivate`,
    method: 'post',
  })
}

/** 租户端：删除分润规则（仅停用状态可删除） */
export function deleteCommissionRule(ruleId: EntityId): Promise<void> {
  return tenantRequest<void>({
    url: `/commission/rules/${ruleId}`,
    method: 'delete',
  })
}
