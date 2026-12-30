<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { ElMessage, vLoading } from 'element-plus'
import { Delete, Edit, Plus } from '@element-plus/icons-vue'
import {
  createRuleOverride,
  deleteRuleOverride,
  updateRuleOverride,
  type CommissionRuleOverrideView,
  type CommissionStrategyType,
  type OverrideMutationRequest,
  type OverrideScopeType,
  type RuleConfigPayload,
} from '@/api/commissionRuleEditor'
import { ApiError } from '@/api/http'
import StatusBadge, { type StatusBadgeTone } from '@/components/StatusBadge.vue'
import type { EntityId } from '@/api/types'
import {
  formatBpsToPercent,
  formatCentsToYuan,
  parsePercentToBps,
  parseYuanToCents,
} from '@/utils/format'

/** 覆盖模式：不参与分润 / 定制比例 / 按件固定金额 */
type OverrideMode = 'EXCLUDE' | 'RATE_BPS' | 'FIXED_AMOUNT'
/** 覆盖策略选择：继承主规则或显式覆盖 */
type OverrideStrategyChoice = 'INHERIT' | CommissionStrategyType

interface EntryRow {
  uid: number
  key: string
  value: string
}

interface Props {
  /** 所属分润规则 ID */
  ruleId: number | string
  /** 主规则策略类型（覆盖规则未指定策略时默认继承） */
  mainStrategyType: CommissionStrategyType
  /** 覆盖规则列表 */
  overrides: CommissionRuleOverrideView[]
  /** 列表加载态 */
  loading?: boolean
  /** 是否拥有写权限（commission:rule:write） */
  canWrite: boolean
  /** 租户最大分润深度（可选，仅用于表单提示与前端校验） */
  maxCommissionDepth?: number | null
}

const props = withDefaults(defineProps<Props>(), {
  loading: false,
  maxCommissionDepth: null,
})

const emit = defineEmits<{
  changed: []
}>()

const DECIMAL_2_RE = /^\d+(?:\.\d{1,2})?$/
const POSITIVE_INT_RE = /^[1-9]\d*$/
const DEFAULT_MAX_TOTAL_RATE_BPS = 5000

const STRATEGY_LABEL: Record<CommissionStrategyType, string> = {
  MULTI_LEVEL_RATE: '多级固定比例',
  TIER_DIFF: '等级极差',
  HYBRID: '混合（多级 + 极差）',
}

/** 按命中优先级排序：SKU 覆盖优先于类目覆盖，同维度按 ID 升序 */
const sortedOverrides = computed(() => {
  return [...props.overrides].sort((a, b) => {
    if (a.scopeType !== b.scopeType) {
      return a.scopeType === 'SKU' ? -1 : 1
    }
    return Number(a.id) - Number(b.id)
  })
})

const drawerOpen = ref(false)
const submitting = ref(false)
const deletingId = ref<EntityId | null>(null)
const editingOverrideId = ref<EntityId | null>(null)
const formError = ref('')
let rowSeed = 1

const formState = reactive<{
  scopeType: OverrideScopeType
  externalTargetId: string
  mode: OverrideMode
  strategyChoice: OverrideStrategyChoice
  levelRows: EntryRow[]
  tierRows: EntryRow[]
}>({
  scopeType: 'SKU',
  externalTargetId: '',
  mode: 'RATE_BPS',
  strategyChoice: 'INHERIT',
  levelRows: [],
  tierRows: [],
})

const drawerTitle = computed(() => (editingOverrideId.value === null ? '新增覆盖规则' : '编辑覆盖规则'))

const effectiveStrategy = computed<CommissionStrategyType>(() =>
  formState.strategyChoice === 'INHERIT' ? props.mainStrategyType : formState.strategyChoice,
)

const showLevelSection = computed(
  () =>
    formState.mode !== 'EXCLUDE' &&
    (effectiveStrategy.value === 'MULTI_LEVEL_RATE' || effectiveStrategy.value === 'HYBRID'),
)

const showTierSection = computed(
  () =>
    formState.mode !== 'EXCLUDE' &&
    (effectiveStrategy.value === 'TIER_DIFF' || effectiveStrategy.value === 'HYBRID'),
)

const unitSuffix = computed(() => (formState.mode === 'FIXED_AMOUNT' ? '元/件' : '%'))

/** 比例覆盖模式下的理论最大总佣金率（纯整数万分比计算） */
const previewTotalRateBps = computed<number | null>(() => {
  if (formState.mode !== 'RATE_BPS') return null
  let levelSum = 0
  if (showLevelSection.value) {
    for (const row of formState.levelRows) {
      if (DECIMAL_2_RE.test(row.value.trim())) {
        levelSum += parsePercentToBps(row.value)
      }
    }
  }
  let tierMax = 0
  if (showTierSection.value) {
    for (const row of formState.tierRows) {
      if (DECIMAL_2_RE.test(row.value.trim())) {
        tierMax = Math.max(tierMax, parsePercentToBps(row.value))
      }
    }
  }
  if (effectiveStrategy.value === 'MULTI_LEVEL_RATE') return levelSum
  if (effectiveStrategy.value === 'TIER_DIFF') return tierMax
  return levelSum + tierMax
})

function nextUid(): number {
  rowSeed += 1
  return rowSeed
}

function bpsToInputText(bps: number): string {
  const formatted = formatBpsToPercent(bps)
  return formatted === '-' ? '0.00' : formatted.replace(/%$/, '')
}

function centsToInputText(cents: number): string {
  const formatted = formatCentsToYuan(cents)
  return formatted === '-' ? '0.00' : formatted
}

function mapToEntryRows(
  source: Record<string, number> | null | undefined,
  formatter: (val: number) => string,
): EntryRow[] {
  if (!source) return []
  return Object.entries(source)
    .sort(([a], [b]) => Number(a) - Number(b))
    .map(([key, val]) => ({
      uid: nextUid(),
      key,
      value: formatter(val),
    }))
}

function ensureDefaultRowsForMode(mode: OverrideMode, strategy: CommissionStrategyType) {
  if (mode === 'EXCLUDE') return
  if ((strategy === 'MULTI_LEVEL_RATE' || strategy === 'HYBRID') && formState.levelRows.length === 0) {
    formState.levelRows = [
      { uid: nextUid(), key: '1', value: mode === 'FIXED_AMOUNT' ? '5.00' : '8.00' },
      { uid: nextUid(), key: '2', value: mode === 'FIXED_AMOUNT' ? '2.00' : '3.00' },
    ]
  }
  if ((strategy === 'TIER_DIFF' || strategy === 'HYBRID') && formState.tierRows.length === 0) {
    formState.tierRows = [
      { uid: nextUid(), key: '1', value: mode === 'FIXED_AMOUNT' ? '2.00' : '2.00' },
      { uid: nextUid(), key: '2', value: mode === 'FIXED_AMOUNT' ? '5.00' : '5.00' },
    ]
  }
}

function openCreateDrawer() {
  editingOverrideId.value = null
  formError.value = ''
  formState.scopeType = 'SKU'
  formState.externalTargetId = ''
  formState.mode = 'RATE_BPS'
  formState.strategyChoice = 'INHERIT'
  formState.levelRows = []
  formState.tierRows = []
  ensureDefaultRowsForMode('RATE_BPS', props.mainStrategyType)
  drawerOpen.value = true
}

function openEditDrawer(record: CommissionRuleOverrideView) {
  editingOverrideId.value = record.id
  formError.value = ''
  formState.scopeType = record.scopeType
  formState.externalTargetId = record.externalTargetId
  if (!record.participate) {
    formState.mode = 'EXCLUDE'
    formState.strategyChoice = 'INHERIT'
    formState.levelRows = []
    formState.tierRows = []
  } else {
    const cfg = record.overrideConfig
    const mode: OverrideMode = cfg?.calculationMode === 'FIXED_AMOUNT' ? 'FIXED_AMOUNT' : 'RATE_BPS'
    formState.mode = mode
    formState.strategyChoice = cfg?.strategyType ?? 'INHERIT'
    if (mode === 'FIXED_AMOUNT') {
      formState.levelRows = mapToEntryRows(cfg?.levelFixedPerUnit, centsToInputText)
      formState.tierRows = mapToEntryRows(cfg?.tierDiffFixedPerUnit, centsToInputText)
    } else {
      formState.levelRows = mapToEntryRows(cfg?.levelRates, bpsToInputText)
      formState.tierRows = mapToEntryRows(cfg?.tierDiffRates, bpsToInputText)
    }
    ensureDefaultRowsForMode(mode, formState.strategyChoice === 'INHERIT' ? props.mainStrategyType : formState.strategyChoice)
  }
  drawerOpen.value = true
}

function handleModeChange(nextMode: OverrideMode) {
  formError.value = ''
  if (nextMode === 'EXCLUDE') return
  formState.levelRows = []
  formState.tierRows = []
  ensureDefaultRowsForMode(nextMode, effectiveStrategy.value)
}

function handleStrategyChange() {
  formError.value = ''
  ensureDefaultRowsForMode(formState.mode, effectiveStrategy.value)
}

function addLevelRow() {
  const used = formState.levelRows.map((item) => Number.parseInt(item.key, 10)).filter(Number.isFinite)
  const nextKey = used.length > 0 ? Math.max(...used) + 1 : 1
  formState.levelRows.push({
    uid: nextUid(),
    key: String(nextKey),
    value: '0.00',
  })
}

function removeLevelRow(uid: number) {
  formState.levelRows = formState.levelRows.filter((row) => row.uid !== uid)
}

function addTierRow() {
  const used = formState.tierRows.map((item) => Number.parseInt(item.key, 10)).filter(Number.isFinite)
  const nextKey = used.length > 0 ? Math.max(...used) + 1 : 1
  formState.tierRows.push({
    uid: nextUid(),
    key: String(nextKey),
    value: '0.00',
  })
}

function removeTierRow(uid: number) {
  formState.tierRows = formState.tierRows.filter((row) => row.uid !== uid)
}

function buildEntryMap(
  rows: EntryRow[],
  options: {
    label: string
    isRate: boolean
    maxKey?: number | null
  },
): { map: Record<string, number>; hasPositive: boolean } {
  const result: Record<string, number> = {}
  let hasPositive = false
  for (const row of rows) {
    const keyText = row.key.trim()
    const valText = row.value.trim()
    if (!POSITIVE_INT_RE.test(keyText)) {
      throw new Error(`${options.label}序号必须为大于等于 1 的正整数`)
    }
    const keyNum = Number.parseInt(keyText, 10)
    if (options.maxKey && keyNum > options.maxKey) {
      throw new Error(`${options.label}深度 ${keyNum} 超出租户最大分润深度 ${options.maxKey}`)
    }
    if (result[String(keyNum)] !== undefined) {
      throw new Error(`${options.label}中存在重复序号 ${keyNum}`)
    }
    if (!DECIMAL_2_RE.test(valText)) {
      throw new Error(`${options.label} ${keyNum} 的数值格式不正确，请输入非负且最多两位小数的数字`)
    }
    if (options.isRate) {
      const bps = parsePercentToBps(valText)
      if (bps < 0 || bps > 10000) {
        throw new Error(`${options.label} ${keyNum} 的比例必须在 0% ~ 100% 之间`)
      }
      if (bps > 0) hasPositive = true
      result[String(keyNum)] = bps
    } else {
      const cents = parseYuanToCents(valText)
      if (cents < 0) {
        throw new Error(`${options.label} ${keyNum} 的单件金额不能为负数`)
      }
      if (cents > 0) hasPositive = true
      result[String(keyNum)] = cents
    }
  }
  return { map: result, hasPositive }
}

function buildMutationPayload(): OverrideMutationRequest {
  const targetId = formState.externalTargetId.trim()
  if (!targetId) {
    throw new Error(formState.scopeType === 'SKU' ? '请填写外部 SKU 编码' : '请填写外部类目编码')
  }
  if (formState.mode === 'EXCLUDE') {
    return {
      scopeType: formState.scopeType,
      externalTargetId: targetId,
      participate: false,
      overrideConfig: null,
    }
  }

  const isRate = formState.mode === 'RATE_BPS'
  const strategy = effectiveStrategy.value
  let levelMap: Record<string, number> = {}
  let tierMap: Record<string, number> = {}

  if (showLevelSection.value) {
    const built = buildEntryMap(formState.levelRows, {
      label: '多级层级',
      isRate,
      maxKey: props.maxCommissionDepth,
    })
    if (!built.hasPositive) {
      throw new Error('当前策略至少需要配置一条大于 0 的多级分润项')
    }
    levelMap = built.map
  }

  if (showTierSection.value) {
    const built = buildEntryMap(formState.tierRows, {
      label: '分销商等级',
      isRate,
    })
    if (!built.hasPositive) {
      throw new Error('当前策略至少需要配置一条大于 0 的等级极差项')
    }
    tierMap = built.map
  }

  if (isRate) {
    const levelSum = Object.values(levelMap).reduce((acc, cur) => acc + cur, 0)
    const tierMax = Object.values(tierMap).reduce((acc, cur) => Math.max(acc, cur), 0)
    const theoreticalMax =
      strategy === 'MULTI_LEVEL_RATE' ? levelSum : strategy === 'TIER_DIFF' ? tierMax : levelSum + tierMax
    if (theoreticalMax >= 10000) {
      throw new Error(`理论最大总佣金率 ${formatBpsToPercent(theoreticalMax)} 必须严格小于 100%`)
    }
  }

  const overrideConfig: RuleConfigPayload = {
    strategyType: formState.strategyChoice === 'INHERIT' ? null : formState.strategyChoice,
    calculationMode: formState.mode,
    levelRates: isRate ? levelMap : null,
    tierDiffRates: isRate ? tierMap : null,
    levelFixedPerUnit: isRate ? null : levelMap,
    tierDiffFixedPerUnit: isRate ? null : tierMap,
  }

  return {
    scopeType: formState.scopeType,
    externalTargetId: targetId,
    participate: true,
    overrideConfig,
  }
}

async function handleSubmit() {
  formError.value = ''
  let payload: OverrideMutationRequest
  try {
    payload = buildMutationPayload()
  } catch (err) {
    formError.value = err instanceof Error ? err.message : '请检查覆盖规则配置'
    return
  }

  submitting.value = true
  try {
    if (editingOverrideId.value === null) {
      await createRuleOverride(props.ruleId, payload)
      ElMessage.success('覆盖规则已新增')
    } else {
      await updateRuleOverride(props.ruleId, editingOverrideId.value, payload)
      ElMessage.success('覆盖规则已更新')
    }
    drawerOpen.value = false
    emit('changed')
  } catch (error) {
    const text = error instanceof ApiError ? error.message : '保存覆盖规则失败，请稍后重试'
    formError.value = text
    ElMessage.error(text)
  } finally {
    submitting.value = false
  }
}

async function handleDelete(record: CommissionRuleOverrideView) {
  deletingId.value = record.id
  try {
    await deleteRuleOverride(props.ruleId, record.id)
    ElMessage.success('覆盖规则已删除')
    emit('changed')
  } catch (error) {
    const text = error instanceof ApiError ? error.message : '删除覆盖规则失败，请稍后重试'
    ElMessage.error(text)
  } finally {
    deletingId.value = null
  }
}

function getModeMeta(record: CommissionRuleOverrideView): { label: string; tone: StatusBadgeTone } {
  if (!record.participate) {
    return { label: '不参与分润', tone: 'error' }
  }
  if (record.overrideConfig?.calculationMode === 'FIXED_AMOUNT') {
    return { label: '按件固定金额', tone: 'warning' }
  }
  return { label: '定制比例', tone: 'info' }
}

function getStrategyText(record: CommissionRuleOverrideView): string {
  if (!record.participate) return '-'
  const explicit = record.overrideConfig?.strategyType
  if (explicit) {
    return STRATEGY_LABEL[explicit]
  }
  return `继承主规则（${STRATEGY_LABEL[props.mainStrategyType]}）`
}

function formatSummaryParts(record: CommissionRuleOverrideView): string[] {
  if (!record.participate) {
    return ['命中该目标的订单行不产生任何多级或极差佣金']
  }
  const cfg = record.overrideConfig
  if (!cfg) return ['-']
  const parts: string[] = []
  const isFixed = cfg.calculationMode === 'FIXED_AMOUNT'
  const levelMap = isFixed ? cfg.levelFixedPerUnit : cfg.levelRates
  const tierMap = isFixed ? cfg.tierDiffFixedPerUnit : cfg.tierDiffRates

  if (levelMap && Object.keys(levelMap).length > 0) {
    const items = Object.entries(levelMap)
      .sort(([a], [b]) => Number(a) - Number(b))
      .map(([k, v]) =>
        isFixed ? `${k}级 ¥${formatCentsToYuan(v)}/件` : `${k}级 ${formatBpsToPercent(v)}`,
      )
    parts.push(`多级：${items.join('，')}`)
  }
  if (tierMap && Object.keys(tierMap).length > 0) {
    const items = Object.entries(tierMap)
      .sort(([a], [b]) => Number(a) - Number(b))
      .map(([k, v]) =>
        isFixed ? `L${k} ¥${formatCentsToYuan(v)}/件` : `L${k} ${formatBpsToPercent(v)}`,
      )
    parts.push(`极差：${items.join('，')}`)
  }
  return parts.length > 0 ? parts : ['-']
}

function formatDateTime(value?: string | null): string {
  if (!value) return '-'
  return value.replace('T', ' ').slice(0, 19)
}

function previewRowScaled(val: string): string {
  const trimmed = val.trim()
  if (!DECIMAL_2_RE.test(trimmed)) return '-'
  if (formState.mode === 'FIXED_AMOUNT') {
    return `${parseYuanToCents(trimmed)} 分`
  }
  return `${parsePercentToBps(trimmed)} bps`
}
</script>

<template>
  <section class="apple-card override-section">
    <div class="section-header">
      <div>
        <h2 class="section-title">SKU / 类目覆盖规则</h2>
        <p class="section-desc">
          针对特定商品 SKU 或类目覆盖默认分润策略，支持「不参与分润」「定制比例」与「按件固定金额」。
        </p>
      </div>
      <el-button v-if="props.canWrite" type="primary" :icon="Plus" @click="openCreateDrawer">
        新增覆盖规则
      </el-button>
    </div>

    <div class="priority-banner">
      <span class="priority-label">命中优先级</span>
      <span class="priority-flow">
        <strong>SKU 覆盖</strong> &gt; <strong>类目覆盖</strong> &gt; <strong>主规则默认配置</strong>
      </span>
      <span class="priority-tip">
        列表已按 SKU 优先于类目排列；按件固定金额超出订单行分润基数时，按「直推 → 间推 → 极差」顺序封顶截断。
      </span>
    </div>

    <el-table
      v-loading="props.loading"
      class="apple-table"
      :data="sortedOverrides"
      row-key="id"
      size="small"
    >
      <template #empty>
        <div class="empty-tip">暂无 SKU 或类目覆盖规则，所有订单行均按上方主规则计算。</div>
      </template>

      <el-table-column label="覆盖维度" width="100">
        <template #default="{ row }">
          <StatusBadge
            :tone="row.scopeType === 'SKU' ? 'info' : 'warning'"
            :label="row.scopeType === 'SKU' ? 'SKU 覆盖' : '类目覆盖'"
          />
        </template>
      </el-table-column>

      <el-table-column prop="externalTargetId" label="目标编码" width="180">
        <template #default="{ row }">
          <span class="target-code tabular-nums">{{ row.externalTargetId }}</span>
        </template>
      </el-table-column>

      <el-table-column label="覆盖类型" width="140">
        <template #default="{ row }">
          <StatusBadge :tone="getModeMeta(row).tone" :label="getModeMeta(row).label" />
        </template>
      </el-table-column>

      <el-table-column label="生效策略" width="160">
        <template #default="{ row }">
          <span class="strategy-text">{{ getStrategyText(row) }}</span>
        </template>
      </el-table-column>

      <el-table-column label="规则配置摘要">
        <template #default="{ row }">
          <div class="summary-lines tabular-nums">
            <div v-for="(line, idx) in formatSummaryParts(row)" :key="idx">{{ line }}</div>
          </div>
        </template>
      </el-table-column>

      <el-table-column prop="updatedAt" label="更新时间" width="170">
        <template #default="{ row }">
          <span class="time-text tabular-nums">{{ formatDateTime(row.updatedAt) }}</span>
        </template>
      </el-table-column>

      <el-table-column v-if="props.canWrite" label="操作" width="130" align="right">
        <template #default="{ row }">
          <el-space :size="4">
            <el-button link type="primary" size="small" :icon="Edit" @click="openEditDrawer(row)">
              编辑
            </el-button>
            <el-popconfirm
              title="确定删除该覆盖规则吗？删除后该目标将恢复走上级覆盖或主规则。"
              confirm-button-text="确认删除"
              cancel-button-text="取消"
              confirm-button-type="danger"
              @confirm="handleDelete(row)"
            >
              <template #reference>
                <el-button
                  link
                  type="danger"
                  size="small"
                  :icon="Delete"
                  :loading="deletingId === row.id"
                >
                  删除
                </el-button>
              </template>
            </el-popconfirm>
          </el-space>
        </template>
      </el-table-column>
    </el-table>

    <el-drawer
      v-model="drawerOpen"
      :title="drawerTitle"
      :size="560"
      :close-on-click-modal="false"
      destroy-on-close
    >
      <el-alert
        v-if="formError"
        type="error"
        show-icon
        :closable="false"
        :title="formError"
        style="margin-bottom: 16px"
      />

      <el-form label-position="top">
        <el-row :gutter="12">
          <el-col :span="10">
            <el-form-item label="覆盖维度" required>
              <el-radio-group v-model="formState.scopeType" style="width: 100%">
                <el-radio-button value="SKU" style="width: 50%; text-align: center">SKU</el-radio-button>
                <el-radio-button value="CATEGORY" style="width: 50%; text-align: center">类目</el-radio-button>
              </el-radio-group>
            </el-form-item>
          </el-col>
          <el-col :span="14">
            <el-form-item
              :label="formState.scopeType === 'SKU' ? '外部 SKU 编码' : '外部类目编码'"
              required
            >
              <el-input
                v-model="formState.externalTargetId"
                :placeholder="formState.scopeType === 'SKU' ? '例如 SKU-1001' : '例如 CAT-BEAUTY'"
                :maxlength="128"
              />
            </el-form-item>
          </el-col>
        </el-row>

        <el-form-item label="覆盖类型" required>
          <el-radio-group
            v-model="formState.mode"
            @change="handleModeChange(formState.mode)"
          >
            <el-radio-button value="EXCLUDE">不参与分润</el-radio-button>
            <el-radio-button value="RATE_BPS">定制比例（%）</el-radio-button>
            <el-radio-button value="FIXED_AMOUNT">按件固定金额（元/件）</el-radio-button>
          </el-radio-group>
          <div class="field-hint">
            <template v-if="formState.mode === 'EXCLUDE'">
              命中该目标的订单行直接跳过算佣，不产生任何多级分润或等级极差。
            </template>
            <template v-else-if="formState.mode === 'RATE_BPS'">
              按万分比替换默认费率，比例精确到 0.01%（1 bps），提交时无浮点误差转换。
            </template>
            <template v-else>
              按单件固定金额（元/件）乘以数量算佣；若总佣金超过订单行实付分润基数，将按直推 → 间推 → 极差顺序截断。
            </template>
          </div>
        </el-form-item>

        <template v-if="formState.mode !== 'EXCLUDE'">
          <el-form-item label="覆盖分润策略">
            <el-select v-model="formState.strategyChoice" @change="handleStrategyChange">
              <el-option value="INHERIT">
                继承主规则（当前：{{ STRATEGY_LABEL[props.mainStrategyType] }}）
              </el-option>
              <el-option value="MULTI_LEVEL_RATE">多级固定比例</el-option>
              <el-option value="TIER_DIFF">等级极差</el-option>
              <el-option value="HYBRID">混合（多级 + 极差）</el-option>
            </el-select>
          </el-form-item>

          <div v-if="showLevelSection" class="config-block">
            <div class="config-block-head">
              <div>
                <span class="config-block-title">多级分润配置</span>
                <span v-if="props.maxCommissionDepth" class="config-block-sub">
                  深度上限 1..{{ props.maxCommissionDepth }} 级
                </span>
              </div>
              <el-button size="small" :icon="Plus" @click="addLevelRow">新增层级</el-button>
            </div>
            <div class="entry-list">
              <div v-for="row in formState.levelRows" :key="row.uid" class="entry-row">
                <el-input v-model="row.key" style="width: 132px" placeholder="1">
                  <template #prepend>第</template>
                  <template #append>级</template>
                </el-input>
                <el-input
                  v-model="row.value"
                  style="flex: 1"
                  :placeholder="formState.mode === 'FIXED_AMOUNT' ? '例如 5.00' : '例如 8.00'"
                >
                  <template #append>{{ unitSuffix }}</template>
                </el-input>
                <span class="scaled-preview tabular-nums">{{ previewRowScaled(row.value) }}</span>
                <el-button
                  text
                  type="danger"
                  size="small"
                  :icon="Delete"
                  :disabled="formState.levelRows.length <= 1"
                  @click="removeLevelRow(row.uid)"
                />
              </div>
            </div>
          </div>

          <div v-if="showTierSection" class="config-block">
            <div class="config-block-head">
              <div>
                <span class="config-block-title">等级极差配置</span>
                <span class="config-block-sub">按分销商等级序号（tierLevel）逐级取差值</span>
              </div>
              <el-button size="small" :icon="Plus" @click="addTierRow">新增等级</el-button>
            </div>
            <div class="entry-list">
              <div v-for="row in formState.tierRows" :key="row.uid" class="entry-row">
                <el-input v-model="row.key" style="width: 132px" placeholder="1">
                  <template #prepend>等级 L</template>
                </el-input>
                <el-input
                  v-model="row.value"
                  style="flex: 1"
                  :placeholder="formState.mode === 'FIXED_AMOUNT' ? '例如 3.00' : '例如 5.00'"
                >
                  <template #append>{{ unitSuffix }}</template>
                </el-input>
                <span class="scaled-preview tabular-nums">{{ previewRowScaled(row.value) }}</span>
                <el-button
                  text
                  type="danger"
                  size="small"
                  :icon="Delete"
                  :disabled="formState.tierRows.length <= 1"
                  @click="removeTierRow(row.uid)"
                />
              </div>
            </div>
          </div>

          <div
            v-if="previewTotalRateBps !== null"
            class="rate-summary-bar"
            :class="{ 'is-warning': previewTotalRateBps > DEFAULT_MAX_TOTAL_RATE_BPS }"
          >
            <span>覆盖规则理论最大总佣金率</span>
            <strong class="tabular-nums">
              {{ formatBpsToPercent(previewTotalRateBps) }}（{{ previewTotalRateBps }} bps）
            </strong>
          </div>
        </template>
      </el-form>

      <template #footer>
        <div class="drawer-footer">
          <el-button @click="drawerOpen = false">取消</el-button>
          <el-button type="primary" :loading="submitting" @click="handleSubmit">保存覆盖规则</el-button>
        </div>
      </template>
    </el-drawer>
  </section>
</template>

<style scoped>
.override-section {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.section-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}

.section-title {
  margin: 0;
  color: var(--apple-text);
  font-size: 16px;
  font-weight: 600;
  line-height: 24px;
}

.section-desc {
  margin: 4px 0 0;
  color: var(--apple-text-secondary);
  font-size: 13px;
  line-height: 20px;
}

.priority-banner {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 12px;
  padding: 10px 14px;
  border: 1px solid var(--apple-border);
  border-radius: var(--apple-radius);
  background: var(--apple-bg-layout);
  font-size: 12px;
  line-height: 18px;
}

.priority-label {
  padding: 1px 8px;
  border-radius: 6px;
  background: rgba(0, 113, 227, 0.12);
  color: var(--apple-primary);
  font-weight: 500;
}

.priority-flow {
  color: var(--apple-text);
}

.priority-tip {
  color: var(--apple-text-secondary);
}

.target-code {
  color: var(--apple-text);
  font-weight: 500;
}

.strategy-text {
  color: var(--apple-text-secondary);
  font-size: 12px;
}

.summary-lines {
  display: flex;
  flex-direction: column;
  gap: 2px;
  color: var(--apple-text);
  font-size: 12px;
}

.time-text {
  color: var(--apple-text-secondary);
  font-size: 12px;
}

.empty-tip {
  padding: 20px 0;
  color: var(--apple-text-tertiary);
  font-size: 13px;
}

.field-hint {
  margin-top: 6px;
  color: var(--apple-text-secondary);
  font-size: 12px;
  line-height: 18px;
}

.config-block {
  margin-bottom: 16px;
  padding: 12px 14px;
  border: 1px solid var(--apple-border);
  border-radius: var(--apple-radius);
  background: var(--apple-bg-container);
}

.config-block-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 10px;
}

.config-block-title {
  color: var(--apple-text);
  font-size: 13px;
  font-weight: 600;
}

.config-block-sub {
  margin-left: 8px;
  color: var(--apple-text-secondary);
  font-size: 12px;
}

.entry-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.entry-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.entry-row :deep(.el-input-group__prepend),
.entry-row :deep(.el-input-group__append) {
  padding: 0 10px;
}

.scaled-preview {
  min-width: 70px;
  color: var(--apple-text-secondary);
  font-size: 12px;
  text-align: right;
}

.rate-summary-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 14px;
  border: 1px solid var(--apple-border);
  border-radius: var(--apple-radius);
  background: var(--apple-bg-layout);
  font-size: 13px;
  color: var(--apple-text);
}

.rate-summary-bar.is-warning {
  border-color: rgba(255, 149, 0, 0.35);
  background: rgba(255, 149, 0, 0.08);
  color: var(--apple-warning-text);
}

.drawer-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
</style>
