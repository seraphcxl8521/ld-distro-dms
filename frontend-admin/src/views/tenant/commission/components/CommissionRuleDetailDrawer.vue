<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import PercentText from '@/components/PercentText.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { ApiError } from '@/api/http'
import {
  fetchCommissionRuleDetail,
  type CalculationMode,
  type CommissionRuleDetailView,
  type CommissionRuleOverrideView,
  type CommissionStrategyType,
  type RuleConfigPayload,
  type RuleStatus,
} from '@/api/commissionRuleEditor'
import type { EntityId } from '@/api/types'

const props = defineProps<{
  open: boolean
  ruleId: EntityId | null
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
}>()

const STRATEGY_LABELS: Record<CommissionStrategyType, string> = {
  MULTI_LEVEL_RATE: '多级比例',
  TIER_DIFF: '等级极差',
  HYBRID: '混合',
}

const MODE_LABELS: Record<CalculationMode, string> = {
  RATE_BPS: '万分比费率',
  FIXED_AMOUNT: '按件固定金额',
}

const STATUS_META: Record<RuleStatus, { label: string; tone: 'success' | 'neutral' }> = {
  ACTIVE: { label: '生效', tone: 'success' },
  INACTIVE: { label: '停用', tone: 'neutral' },
}

const loading = ref(false)
const errorMessage = ref('')
const detail = ref<CommissionRuleDetailView | null>(null)
let requestSeq = 0

const openModel = computed({
  get: () => props.open,
  set: (value: boolean) => emit('update:open', value),
})

const title = computed(() =>
  detail.value ? `分润规则明细 · ${detail.value.rule.ruleName}` : '分润规则明细',
)

const ruleConfig = computed<RuleConfigPayload>(() => detail.value?.rule.ruleConfig ?? {})

function rateEntries(map: Record<string, number> | null | undefined) {
  return Object.entries(map ?? {})
    .map(([key, value]) => ({ key: Number(key), bps: Number(value) }))
    .filter((item) => Number.isFinite(item.key))
    .sort((a, b) => a.key - b.key)
}

function fixedEntries(map: Record<string, number> | null | undefined) {
  return Object.entries(map ?? {})
    .map(([key, value]) => ({ key: Number(key), cents: Number(value) }))
    .filter((item) => Number.isFinite(item.key))
    .sort((a, b) => a.key - b.key)
}

function formatMoney(cents: number): string {
  return `¥${(cents / 100).toFixed(2)}`
}

function configSummary(config: RuleConfigPayload | null | undefined): string {
  if (!config) return '-'
  const parts: string[] = []
  const levels = rateEntries(config.levelRates)
  if (levels.length > 0) {
    parts.push(`多级：${levels.map((item) => `第${item.key}层 ${(item.bps / 100).toFixed(2)}%`).join('、')}`)
  }
  const tierRates = rateEntries(config.tierDiffRates)
  if (tierRates.length > 0) {
    parts.push(`极差：${tierRates.map((item) => `Lv.${item.key} ${(item.bps / 100).toFixed(2)}%`).join('、')}`)
  }
  const levelFixed = fixedEntries(config.levelFixedPerUnit)
  if (levelFixed.length > 0) {
    parts.push(`多级固定：${levelFixed.map((item) => `第${item.key}层 ${formatMoney(item.cents)}`).join('、')}`)
  }
  const tierFixed = fixedEntries(config.tierDiffFixedPerUnit)
  if (tierFixed.length > 0) {
    parts.push(`极差固定：${tierFixed.map((item) => `Lv.${item.key} ${formatMoney(item.cents)}`).join('、')}`)
  }
  return parts.length > 0 ? parts.join('；') : '-'
}

function overrideSummary(override: CommissionRuleOverrideView): string {
  if (!override.participate) return '不参与分润'
  return configSummary(override.overrideConfig)
}

function formatDateTime(value?: string | null): string {
  if (!value) return '-'
  return value.replace('T', ' ').slice(0, 19)
}

async function loadDetail(ruleId: EntityId) {
  const seq = ++requestSeq
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await fetchCommissionRuleDetail(ruleId)
    if (seq !== requestSeq) return
    detail.value = result
  } catch (error) {
    if (seq !== requestSeq) return
    detail.value = null
    errorMessage.value = error instanceof ApiError ? error.message : '加载分润规则明细失败'
  } finally {
    if (seq === requestSeq) loading.value = false
  }
}

function handleRetry() {
  if (props.ruleId !== null) {
    void loadDetail(props.ruleId)
  }
}

watch(
  () => [props.open, props.ruleId] as const,
  ([open, ruleId]) => {
    if (open && ruleId !== null) {
      void loadDetail(ruleId)
    } else if (!open) {
      requestSeq += 1
      loading.value = false
      errorMessage.value = ''
      detail.value = null
    }
  },
)
</script>

<template>
  <el-drawer v-model="openModel" :title="title" size="760px" destroy-on-close>
    <div v-loading="loading" class="drawer-content">
      <div v-if="errorMessage" class="drawer-error">
        <el-alert type="error" show-icon :closable="false" :title="errorMessage" />
        <el-button class="retry-button" @click="handleRetry">重试</el-button>
      </div>

      <template v-else-if="detail">
        <section class="detail-section">
          <h3 class="section-title">基本信息</h3>
          <el-descriptions border size="small" :column="2">
            <el-descriptions-item label="规则名称">
              {{ detail.rule.ruleName }}
            </el-descriptions-item>
            <el-descriptions-item label="规则 ID">
              <span class="tabular-nums">{{ detail.rule.id }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="版本">
              <span class="tabular-nums">v{{ detail.rule.version }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="策略类型">
              {{ STRATEGY_LABELS[detail.rule.strategyType] ?? detail.rule.strategyType }}
            </el-descriptions-item>
            <el-descriptions-item label="计算模式">
              {{ MODE_LABELS[ruleConfig.calculationMode ?? 'RATE_BPS'] ?? ruleConfig.calculationMode }}
            </el-descriptions-item>
            <el-descriptions-item label="状态">
              <StatusBadge
                :tone="STATUS_META[detail.rule.status]?.tone ?? 'neutral'"
                :label="STATUS_META[detail.rule.status]?.label ?? detail.rule.status"
              />
            </el-descriptions-item>
            <el-descriptions-item label="默认规则">
              {{ detail.rule.isDefault ? '是' : '否' }}
            </el-descriptions-item>
            <el-descriptions-item label="创建时间">
              <span class="tabular-nums">{{ formatDateTime(detail.rule.createdAt) }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="更新时间">
              <span class="tabular-nums">{{ formatDateTime(detail.rule.updatedAt) }}</span>
            </el-descriptions-item>
          </el-descriptions>
        </section>

        <section class="detail-section">
          <h3 class="section-title">规则配置</h3>
          <el-descriptions border size="small" :column="2">
            <el-descriptions-item label="多级固定比例（levelRates）" :span="2">
              <div v-if="rateEntries(ruleConfig.levelRates).length > 0" class="rate-list">
                <span v-for="item in rateEntries(ruleConfig.levelRates)" :key="item.key" class="rate-chip">
                  第 {{ item.key }} 层：<PercentText :bps="item.bps" />
                </span>
              </div>
              <span v-else>-</span>
            </el-descriptions-item>
            <el-descriptions-item label="等级极差比例（tierDiffRates）" :span="2">
              <div v-if="rateEntries(ruleConfig.tierDiffRates).length > 0" class="rate-list">
                <span v-for="item in rateEntries(ruleConfig.tierDiffRates)" :key="item.key" class="rate-chip">
                  Lv.{{ item.key }}：<PercentText :bps="item.bps" />
                </span>
              </div>
              <span v-else>-</span>
            </el-descriptions-item>
            <el-descriptions-item label="多级按件固定金额（levelFixedPerUnit）" :span="2">
              <div v-if="fixedEntries(ruleConfig.levelFixedPerUnit).length > 0" class="rate-list">
                <span v-for="item in fixedEntries(ruleConfig.levelFixedPerUnit)" :key="item.key" class="rate-chip">
                  第 {{ item.key }} 层：{{ formatMoney(item.cents) }}
                </span>
              </div>
              <span v-else>-</span>
            </el-descriptions-item>
            <el-descriptions-item label="极差按件固定金额（tierDiffFixedPerUnit）" :span="2">
              <div v-if="fixedEntries(ruleConfig.tierDiffFixedPerUnit).length > 0" class="rate-list">
                <span v-for="item in fixedEntries(ruleConfig.tierDiffFixedPerUnit)" :key="item.key" class="rate-chip">
                  Lv.{{ item.key }}：{{ formatMoney(item.cents) }}
                </span>
              </div>
              <span v-else>-</span>
            </el-descriptions-item>
          </el-descriptions>
        </section>

        <section class="detail-section">
          <h3 class="section-title">SKU / 类目覆盖规则（{{ detail.overrides.length }}）</h3>
          <el-table class="apple-table" size="small" :data="detail.overrides" row-key="id">
            <el-table-column label="维度" width="90">
              <template #default="{ row }">
                {{ row.scopeType === 'SKU' ? 'SKU' : '类目' }}
              </template>
            </el-table-column>
            <el-table-column prop="externalTargetId" label="目标 ID" min-width="170" />
            <el-table-column label="是否参与" width="90">
              <template #default="{ row }">{{ row.participate ? '参与' : '不参与' }}</template>
            </el-table-column>
            <el-table-column label="覆盖配置" min-width="240">
              <template #default="{ row }">{{ overrideSummary(row as CommissionRuleOverrideView) }}</template>
            </el-table-column>
            <template #empty>
              <el-empty description="该规则暂无覆盖配置" />
            </template>
          </el-table>
          <p class="section-hint">
            规则与覆盖配置展示当前最新版本；分润明细按生成时固化的类型、层级与比例快照计算，历史规则变更不回写明细。
          </p>
        </section>
      </template>

      <el-empty v-else description="暂无分润规则明细" />
    </div>
  </el-drawer>
</template>

<style scoped>
.drawer-content {
  min-height: 120px;
}

.detail-section {
  margin-bottom: 20px;
}

.section-title {
  margin: 0 0 10px;
  color: var(--apple-text);
  font-size: 15px;
  font-weight: 600;
  line-height: 22px;
}

.section-hint {
  margin: 8px 0 0;
  color: var(--apple-text-tertiary);
  font-size: 12px;
  line-height: 18px;
}

.rate-list {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 12px;
}

.rate-chip {
  white-space: nowrap;
}

.drawer-error {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 12px;
}

.retry-button {
  align-self: flex-start;
}
</style>
