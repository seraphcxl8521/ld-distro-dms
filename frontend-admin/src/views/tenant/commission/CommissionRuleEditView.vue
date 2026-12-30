<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  ArrowLeft,
  Check,
  CircleCheck,
  CircleClose,
  Delete,
  Plus,
} from '@element-plus/icons-vue'
import {
  activateCommissionRule,
  createCommissionRule,
  deactivateCommissionRule,
  fetchCommissionRuleDetail,
  fetchTenantCommissionSetting,
  listRuleOverrides,
  updateCommissionRule,
  type CommissionRuleDetailView,
  type CommissionRuleOverrideView,
  type CommissionStrategyType,
  type RuleConfigPayload,
  type RuleStatus,
} from '@/api/commissionRuleEditor'
import { ApiError } from '@/api/http'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import { formatBpsToPercent, parsePercentToBps } from '@/utils/format'
import { hasPermission } from '@/utils/permission'
import RuleOverrideSection from './components/RuleOverrideSection.vue'
import RuleSimulatePanel from './components/RuleSimulatePanel.vue'

interface RateEntryRow {
  uid: number
  key: string
  percent: string
}

const DECIMAL_2_RE = /^\d+(?:\.\d{1,2})?$/
const POSITIVE_INT_RE = /^[1-9]\d*$/
const DEFAULT_MAX_TOTAL_RATE_BPS = 5000

const STRATEGY_OPTIONS: Array<{ value: CommissionStrategyType; label: string; desc: string }> = [
  {
    value: 'MULTI_LEVEL_RATE',
    label: '多级固定比例',
    desc: '按有效归因链深度（第 1 级直推、第 2..N 级间推）分别按固定万分比算佣。',
  },
  {
    value: 'TIER_DIFF',
    label: '等级极差',
    desc: '按归因链由近及远根据分销商等级序号（tierLevel）取差值，平级与越级为 0。',
  },
  {
    value: 'HYBRID',
    label: '混合策略（多级 + 极差）',
    desc: '多级固定比例与等级极差独立并行计算并分别记账，适合高阶分级激励。',
  },
]

const route = useRoute()
const router = useRouter()
const tenantAuth = useTenantAuthStore()

const canWrite = computed(() => hasPermission(tenantAuth.permissions, 'commission:rule:write'))
const canReadSetting = computed(() => hasPermission(tenantAuth.permissions, 'tenant:setting:read'))

const ruleIdParam = computed<string | null>(() => {
  const raw = route.params.ruleId
  if (typeof raw === 'string' && raw.trim()) return raw.trim()
  if (Array.isArray(raw) && raw[0]?.trim()) return raw[0].trim()
  return null
})

const isEditMode = computed(() => ruleIdParam.value !== null)

const pageTitle = computed(() => {
  if (!isEditMode.value) return '新建分润规则'
  return canWrite.value ? '配置分润规则' : '查看分润规则'
})

const loading = ref(false)
const saving = ref(false)
const statusActionLoading = ref(false)
const overridesLoading = ref(false)
const formError = ref('')
const loadError = ref('')

const detail = ref<CommissionRuleDetailView | null>(null)
const overrides = ref<CommissionRuleOverrideView[]>([])
const maxCommissionDepth = ref<number | null>(null)
const selfPurchaseEnabled = ref<boolean | null>(null)
const savedSnapshot = ref<string>('')

let rowSeed = 1

function nextUid(): number {
  rowSeed += 1
  return rowSeed
}

const formState = reactive<{
  ruleName: string
  strategyType: CommissionStrategyType
  initialStatus: RuleStatus
  initialDefault: boolean
  levelRows: RateEntryRow[]
  tierRows: RateEntryRow[]
}>({
  ruleName: '',
  strategyType: 'MULTI_LEVEL_RATE',
  initialStatus: 'INACTIVE',
  initialDefault: false,
  levelRows: [],
  tierRows: [],
})

const showLevelSection = computed(
  () => formState.strategyType === 'MULTI_LEVEL_RATE' || formState.strategyType === 'HYBRID',
)
const showTierSection = computed(
  () => formState.strategyType === 'TIER_DIFF' || formState.strategyType === 'HYBRID',
)

const currentStrategyDesc = computed(
  () => STRATEGY_OPTIONS.find((item) => item.value === formState.strategyType)?.desc ?? '',
)

/** 纯整数计算当前表单的理论最大总佣金率（万分比） */
const theoreticalMaxRateBps = computed(() => {
  let levelSum = 0
  if (showLevelSection.value) {
    for (const row of formState.levelRows) {
      if (DECIMAL_2_RE.test(row.percent.trim())) {
        levelSum += parsePercentToBps(row.percent)
      }
    }
  }
  let tierMax = 0
  if (showTierSection.value) {
    for (const row of formState.tierRows) {
      if (DECIMAL_2_RE.test(row.percent.trim())) {
        tierMax = Math.max(tierMax, parsePercentToBps(row.percent))
      }
    }
  }
  if (formState.strategyType === 'MULTI_LEVEL_RATE') return levelSum
  if (formState.strategyType === 'TIER_DIFF') return tierMax
  return levelSum + tierMax
})

function serializeCurrentForm(): string {
  return JSON.stringify({
    ruleName: formState.ruleName.trim(),
    strategyType: formState.strategyType,
    levelRows: formState.levelRows.map((row) => [row.key.trim(), row.percent.trim()]),
    tierRows: formState.tierRows.map((row) => [row.key.trim(), row.percent.trim()]),
  })
}

const hasUnsavedChanges = computed(() => {
  if (!isEditMode.value || !detail.value || !canWrite.value) return false
  return savedSnapshot.value !== '' && savedSnapshot.value !== serializeCurrentForm()
})

function bpsToPercentInput(bps: number): string {
  const text = formatBpsToPercent(bps)
  return text === '-' ? '0.00' : text.replace(/%$/, '')
}

function mapToRateRows(source: Record<string, number> | null | undefined): RateEntryRow[] {
  if (!source) return []
  return Object.entries(source)
    .sort(([a], [b]) => Number(a) - Number(b))
    .map(([key, bps]) => ({
      uid: nextUid(),
      key,
      percent: bpsToPercentInput(bps),
    }))
}

function initCreateForm() {
  detail.value = null
  overrides.value = []
  loadError.value = ''
  formError.value = ''
  formState.ruleName = ''
  formState.strategyType = 'MULTI_LEVEL_RATE'
  formState.initialStatus = 'INACTIVE'
  formState.initialDefault = false
  formState.levelRows = [
    { uid: nextUid(), key: '1', percent: '10.00' },
    { uid: nextUid(), key: '2', percent: '5.00' },
  ]
  formState.tierRows = [
    { uid: nextUid(), key: '1', percent: '3.00' },
    { uid: nextUid(), key: '2', percent: '6.00' },
  ]
  savedSnapshot.value = ''
}

function applyRuleDetail(data: CommissionRuleDetailView) {
  detail.value = data
  overrides.value = data.overrides ?? []
  formError.value = ''
  formState.ruleName = data.rule.ruleName
  formState.strategyType = data.rule.strategyType
  formState.levelRows = mapToRateRows(data.rule.ruleConfig?.levelRates)
  formState.tierRows = mapToRateRows(data.rule.ruleConfig?.tierDiffRates)

  if (showLevelSection.value && formState.levelRows.length === 0) {
    formState.levelRows = [{ uid: nextUid(), key: '1', percent: '0.00' }]
  }
  if (showTierSection.value && formState.tierRows.length === 0) {
    formState.tierRows = [{ uid: nextUid(), key: '1', percent: '0.00' }]
  }
  savedSnapshot.value = serializeCurrentForm()
}

async function loadRuleDetail(id: string) {
  loading.value = true
  loadError.value = ''
  try {
    const data = await fetchCommissionRuleDetail(id)
    applyRuleDetail(data)
  } catch (error) {
    const text = error instanceof ApiError ? error.message : '加载分润规则详情失败'
    loadError.value = text
    ElMessage.error(text)
  } finally {
    loading.value = false
  }
}

async function refreshOverrides() {
  if (!ruleIdParam.value) return
  overridesLoading.value = true
  try {
    overrides.value = await listRuleOverrides(ruleIdParam.value)
  } catch (error) {
    const text = error instanceof ApiError ? error.message : '刷新覆盖规则列表失败'
    ElMessage.error(text)
  } finally {
    overridesLoading.value = false
  }
}

async function loadTenantSettingSafely() {
  if (!canReadSetting.value) return
  try {
    const setting = await fetchTenantCommissionSetting()
    maxCommissionDepth.value = setting.maxCommissionDepth
    selfPurchaseEnabled.value = setting.selfPurchaseCommission
  } catch {
    // 租户设置仅作为辅助参考，读取失败不阻塞主流程
  }
}

function handleStrategyChange() {
  formError.value = ''
  if (showLevelSection.value && formState.levelRows.length === 0) {
    formState.levelRows = [
      { uid: nextUid(), key: '1', percent: '10.00' },
      { uid: nextUid(), key: '2', percent: '5.00' },
    ]
  }
  if (showTierSection.value && formState.tierRows.length === 0) {
    formState.tierRows = [
      { uid: nextUid(), key: '1', percent: '3.00' },
      { uid: nextUid(), key: '2', percent: '6.00' },
    ]
  }
}

function handleInitialStatusChange() {
  if (formState.initialStatus !== 'ACTIVE') {
    formState.initialDefault = false
  }
}

function addLevelRow() {
  const used = formState.levelRows.map((item) => Number.parseInt(item.key, 10)).filter(Number.isFinite)
  const nextKey = used.length > 0 ? Math.max(...used) + 1 : 1
  formState.levelRows.push({ uid: nextUid(), key: String(nextKey), percent: '0.00' })
}

function removeLevelRow(uid: number) {
  formState.levelRows = formState.levelRows.filter((row) => row.uid !== uid)
}

function addTierRow() {
  const used = formState.tierRows.map((item) => Number.parseInt(item.key, 10)).filter(Number.isFinite)
  const nextKey = used.length > 0 ? Math.max(...used) + 1 : 1
  formState.tierRows.push({ uid: nextUid(), key: String(nextKey), percent: '0.00' })
}

function removeTierRow(uid: number) {
  formState.tierRows = formState.tierRows.filter((row) => row.uid !== uid)
}

function buildRateMap(
  rows: RateEntryRow[],
  options: { label: string; maxKey?: number | null },
): { map: Record<string, number>; hasPositive: boolean } {
  const result: Record<string, number> = {}
  let hasPositive = false
  for (const row of rows) {
    const keyText = row.key.trim()
    const percentText = row.percent.trim()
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
    if (!DECIMAL_2_RE.test(percentText)) {
      throw new Error(`${options.label} ${keyNum} 的比例格式不正确，请输入非负且最多两位小数的百分比`)
    }
    const bps = parsePercentToBps(percentText)
    if (bps < 0 || bps > 10000) {
      throw new Error(`${options.label} ${keyNum} 的比例必须在 0% ~ 100% 之间`)
    }
    if (bps > 0) hasPositive = true
    result[String(keyNum)] = bps
  }
  return { map: result, hasPositive }
}

function buildRuleConfigPayload(): RuleConfigPayload {
  let levelRates: Record<string, number> = {}
  let tierDiffRates: Record<string, number> = {}

  if (showLevelSection.value) {
    const built = buildRateMap(formState.levelRows, {
      label: '多级层级',
      maxKey: maxCommissionDepth.value,
    })
    if (!built.hasPositive) {
      throw new Error('当前策略至少需要配置一条大于 0% 的多级分润比例')
    }
    levelRates = built.map
  }

  if (showTierSection.value) {
    const built = buildRateMap(formState.tierRows, {
      label: '分销商等级',
    })
    if (!built.hasPositive) {
      throw new Error('当前策略至少需要配置一条大于 0% 的等级极差比例')
    }
    tierDiffRates = built.map
  }

  const levelSum = Object.values(levelRates).reduce((acc, cur) => acc + cur, 0)
  const tierMax = Object.values(tierDiffRates).reduce((acc, cur) => Math.max(acc, cur), 0)
  const theoreticalMax =
    formState.strategyType === 'MULTI_LEVEL_RATE'
      ? levelSum
      : formState.strategyType === 'TIER_DIFF'
        ? tierMax
        : levelSum + tierMax

  if (theoreticalMax >= 10000) {
    throw new Error(`理论最大总佣金率 ${formatBpsToPercent(theoreticalMax)} 必须严格小于 100%`)
  }

  return {
    strategyType: formState.strategyType,
    calculationMode: 'RATE_BPS',
    levelRates,
    tierDiffRates,
    levelFixedPerUnit: null,
    tierDiffFixedPerUnit: null,
  }
}

async function handleSave() {
  if (!canWrite.value) return
  formError.value = ''
  const ruleName = formState.ruleName.trim()
  if (!ruleName) {
    formError.value = '请填写分润规则名称'
    return
  }

  let ruleConfig: RuleConfigPayload
  try {
    ruleConfig = buildRuleConfigPayload()
  } catch (err) {
    formError.value = err instanceof Error ? err.message : '请检查规则配置'
    return
  }

  saving.value = true
  try {
    if (!isEditMode.value) {
      const created = await createCommissionRule({
        ruleName,
        strategyType: formState.strategyType,
        ruleConfig,
        status: formState.initialStatus,
        isDefault: formState.initialStatus === 'ACTIVE' && formState.initialDefault,
      })
      ElMessage.success('分润规则已创建，现可继续配置 SKU/类目覆盖并执行试算')
      applyRuleDetail(created)
      await router.replace({
        name: 'tenant-commission-rule-edit',
        params: { ruleId: String(created.rule.id) },
      })
    } else if (ruleIdParam.value) {
      const updated = await updateCommissionRule(ruleIdParam.value, {
        ruleName,
        strategyType: formState.strategyType,
        ruleConfig,
      })
      applyRuleDetail(updated)
      ElMessage.success(`分润规则已保存（当前版本 v${updated.rule.version}）`)
    }
  } catch (error) {
    const text = error instanceof ApiError ? error.message : '保存分润规则失败，请稍后重试'
    formError.value = text
    ElMessage.error(text)
  } finally {
    saving.value = false
  }
}

async function handleActivateAsDefault() {
  if (!ruleIdParam.value || !canWrite.value) return
  statusActionLoading.value = true
  try {
    const updated = await activateCommissionRule(ruleIdParam.value, true)
    applyRuleDetail(updated)
    ElMessage.success('已启用该规则并设为租户默认生效规则')
  } catch (error) {
    const text = error instanceof ApiError ? error.message : '启用规则失败'
    ElMessage.error(text)
  } finally {
    statusActionLoading.value = false
  }
}

async function handleDeactivate() {
  if (!ruleIdParam.value || !canWrite.value) return
  statusActionLoading.value = true
  try {
    const updated = await deactivateCommissionRule(ruleIdParam.value)
    applyRuleDetail(updated)
    ElMessage.success('已停用该分润规则')
  } catch (error) {
    const text = error instanceof ApiError ? error.message : '停用规则失败'
    ElMessage.error(text)
  } finally {
    statusActionLoading.value = false
  }
}

function goBackToList() {
  void router.push('/tenant/commission/rules')
}

function previewRowBps(percent: string): string {
  const trimmed = percent.trim()
  if (!DECIMAL_2_RE.test(trimmed)) return '-'
  return `${parsePercentToBps(trimmed)} bps`
}

function formatDateTime(value?: string | null): string {
  if (!value) return '-'
  return value.replace('T', ' ').slice(0, 19)
}

watch(
  ruleIdParam,
  (nextId) => {
    if (nextId) {
      void loadRuleDetail(nextId)
    } else {
      initCreateForm()
    }
  },
  { immediate: true },
)

onMounted(() => {
  void loadTenantSettingSafely()
})
</script>

<template>
  <div class="rule-editor-page">
    <PageHeader :title="pageTitle">
      <template #subtitle>
        <div v-if="isEditMode && detail" class="header-meta">
          <span class="tabular-nums">规则 ID #{{ detail.rule.id }}</span>
          <span class="meta-dot">·</span>
          <span class="tabular-nums">版本 v{{ detail.rule.version }}</span>
          <StatusBadge
            :tone="detail.rule.status === 'ACTIVE' ? 'success' : 'neutral'"
            :label="detail.rule.status === 'ACTIVE' ? '已启用' : '已停用'"
          />
          <StatusBadge v-if="detail.rule.isDefault" tone="info" label="当前默认规则" />
          <span class="meta-dot">·</span>
          <span class="tabular-nums">更新于 {{ formatDateTime(detail.rule.updatedAt) }}</span>
        </div>
        <span v-else>
          主规则采用万分比比例模式（零浮点误差转换）；保存后可继续配置 SKU/类目覆盖（含按件固定金额）与在线试算。
        </span>
      </template>

      <template #extra>
        <el-button :icon="ArrowLeft" @click="goBackToList">返回规则列表</el-button>

        <template v-if="canWrite && isEditMode && detail">
          <el-popconfirm
            v-if="detail.rule.status === 'INACTIVE'"
            title="启用并设为默认规则将自动取消同租户原默认规则，确认继续？"
            confirm-button-text="确认启用"
            cancel-button-text="取消"
            :width="280"
            @confirm="handleActivateAsDefault"
          >
            <template #reference>
              <el-button :icon="CircleCheck" :loading="statusActionLoading">
                启用并设为默认
              </el-button>
            </template>
          </el-popconfirm>

          <el-popconfirm
            v-else
            title="停用该规则后新订单将不再命中它；若为默认规则，将同步取消默认标记。确认停用？"
            confirm-button-text="确认停用"
            cancel-button-text="取消"
            confirm-button-type="danger"
            :width="300"
            @confirm="handleDeactivate"
          >
            <template #reference>
              <el-button type="danger" plain :icon="CircleClose" :loading="statusActionLoading">
                停用规则
              </el-button>
            </template>
          </el-popconfirm>
        </template>

        <el-button
          v-if="canWrite"
          type="primary"
          :icon="Check"
          :loading="saving"
          :disabled="loading || Boolean(loadError)"
          @click="handleSave"
        >
          {{ isEditMode ? '保存规则' : '创建规则' }}
        </el-button>
      </template>
    </PageHeader>

    <el-alert
      v-if="!canWrite"
      type="info"
      show-icon
      :closable="false"
      title="当前账号仅具备分润规则只读权限（commission:rule:read），页面已切换为只读展示；您仍可使用下方在线试算面板。"
    />

    <el-alert
      v-if="!canWrite && !isEditMode"
      type="warning"
      show-icon
      :closable="false"
      title="当前账号缺少分润规则编辑权限（commission:rule:write），无法新建分润规则。"
    />

    <el-alert v-if="loadError" type="error" show-icon :closable="false" :title="loadError">
      <div class="alert-action-row">
        <el-button size="small" @click="ruleIdParam && loadRuleDetail(ruleIdParam)">
          重新加载
        </el-button>
      </div>
    </el-alert>

    <div v-loading="loading" class="editor-spin-wrap">
      <div v-if="!loadError" class="editor-sections">
        <!-- 一、规则主体配置 -->
        <section class="apple-card rule-main-card">
          <div class="section-header">
            <div>
              <h2 class="section-title">规则主体配置</h2>
              <p class="section-desc">
                编辑保存将原地递增版本号，不影响历史已固化分润及后续逆向冲正。
              </p>
            </div>
            <div class="header-badges">
              <StatusBadge tone="info" label="计算模式：万分比比例（RATE_BPS）" />
              <StatusBadge
                v-if="maxCommissionDepth !== null"
                tone="neutral"
                :label="`租户最大深度：${maxCommissionDepth} 级`"
              />
            </div>
          </div>

          <el-alert v-if="formError" type="error" show-icon :closable="false" :title="formError" />

          <el-form label-position="top" :disabled="!canWrite">
            <el-row :gutter="16">
              <el-col :xs="24" :md="12">
                <el-form-item label="规则名称" required>
                  <el-input
                    v-model="formState.ruleName"
                    placeholder="例如：标准两级直推 + 黄金极差方案"
                    :maxlength="64"
                    show-word-limit
                  />
                </el-form-item>
              </el-col>

              <el-col v-if="!isEditMode" :xs="24" :md="12">
                <el-form-item label="创建后状态">
                  <div class="initial-status-row">
                    <el-radio-group
                      v-model="formState.initialStatus"
                      @change="handleInitialStatusChange"
                    >
                      <el-radio-button value="INACTIVE">保存为草稿（停用）</el-radio-button>
                      <el-radio-button value="ACTIVE">创建并立即启用</el-radio-button>
                    </el-radio-group>
                    <el-checkbox
                      v-model="formState.initialDefault"
                      :disabled="formState.initialStatus !== 'ACTIVE'"
                    >
                      同时设为默认规则
                    </el-checkbox>
                  </div>
                </el-form-item>
              </el-col>
            </el-row>

            <el-form-item label="分润策略类型" required>
              <div class="strategy-field">
                <el-radio-group
                  v-model="formState.strategyType"
                  @change="handleStrategyChange"
                >
                  <el-radio-button v-for="opt in STRATEGY_OPTIONS" :key="opt.value" :value="opt.value">
                    {{ opt.label }}
                  </el-radio-button>
                </el-radio-group>
                <div class="field-hint">{{ currentStrategyDesc }}</div>
              </div>
            </el-form-item>

            <div class="rate-panels-grid" :class="{ 'is-two-col': showLevelSection && showTierSection }">
              <!-- 多级比例配置 -->
              <div v-if="showLevelSection" class="rate-panel">
                <div class="rate-panel-head">
                  <div>
                    <span class="rate-panel-title">多级固定比例（levelRates）</span>
                    <span class="rate-panel-sub">第 1 级为直推（DIRECT），第 2 级及以上为间推（INDIRECT）</span>
                  </div>
                  <el-button v-if="canWrite" size="small" :icon="Plus" @click="addLevelRow">
                    新增层级
                  </el-button>
                </div>

                <div class="rate-rows">
                  <div v-for="row in formState.levelRows" :key="row.uid" class="rate-row">
                    <el-input
                      v-model="row.key"
                      style="width: 132px"
                      placeholder="1"
                    >
                      <template #prepend>第</template>
                      <template #append>级</template>
                    </el-input>
                    <el-input
                      v-model="row.percent"
                      style="flex: 1"
                      placeholder="例如 10.00"
                    >
                      <template #append>%</template>
                    </el-input>
                    <span class="bps-badge tabular-nums">{{ previewRowBps(row.percent) }}</span>
                    <el-button
                      v-if="canWrite"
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

              <!-- 等级极差配置 -->
              <div v-if="showTierSection" class="rate-panel">
                <div class="rate-panel-head">
                  <div>
                    <span class="rate-panel-title">等级极差比例（tierDiffRates）</span>
                    <span class="rate-panel-sub">按分销商等级序号（tierLevel）索引，未配置等级安全视为 0%</span>
                  </div>
                  <el-button v-if="canWrite" size="small" :icon="Plus" @click="addTierRow">
                    新增等级
                  </el-button>
                </div>

                <div class="rate-rows">
                  <div v-for="row in formState.tierRows" :key="row.uid" class="rate-row">
                    <el-input
                      v-model="row.key"
                      style="width: 132px"
                      placeholder="1"
                    >
                      <template #prepend>等级 L</template>
                    </el-input>
                    <el-input
                      v-model="row.percent"
                      style="flex: 1"
                      placeholder="例如 5.00"
                    >
                      <template #append>%</template>
                    </el-input>
                    <span class="bps-badge tabular-nums">{{ previewRowBps(row.percent) }}</span>
                    <el-button
                      v-if="canWrite"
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
            </div>

            <div
              class="cap-summary-card"
              :class="{
                'is-danger': theoreticalMaxRateBps >= 10000,
                'is-warning':
                  theoreticalMaxRateBps > DEFAULT_MAX_TOTAL_RATE_BPS && theoreticalMaxRateBps < 10000,
              }"
            >
              <div>
                <div class="cap-title">单订单行理论最大总佣金率</div>
                <div class="cap-desc">
                  默认租户封顶上限为 50.00%（5000 bps），平台硬上限严格小于 100.00%；按件固定金额请在下方 SKU/类目覆盖中配置。
                </div>
              </div>
              <div class="cap-value tabular-nums">
                <span class="cap-percent">{{ formatBpsToPercent(theoreticalMaxRateBps) }}</span>
                <span class="cap-bps">{{ theoreticalMaxRateBps }} bps</span>
              </div>
            </div>
          </el-form>
        </section>

        <!-- 新建态引导 -->
        <section v-if="!isEditMode" class="apple-card create-guide-card">
          <div class="guide-title">保存后可继续配置 SKU/类目覆盖与在线试算</div>
          <p class="guide-desc">
            创建并保存主规则后，页面将自动切换至配置态，您可以为特定商品 SKU 或类目配置「不参与分润」「定制比例」或「按件固定金额」，并使用交互式试算面板实时验证各级分润结果。
          </p>
        </section>

        <!-- 二、SKU/类目覆盖规则 & 三、在线试算 -->
        <template v-else-if="detail">
          <RuleOverrideSection
            :rule-id="detail.rule.id"
            :main-strategy-type="detail.rule.strategyType"
            :overrides="overrides"
            :loading="overridesLoading"
            :can-write="canWrite"
            :max-commission-depth="maxCommissionDepth"
            @changed="refreshOverrides"
          />

          <RuleSimulatePanel
            :rule-id="detail.rule.id"
            :rule-version="detail.rule.version"
            :has-unsaved-changes="hasUnsavedChanges"
            :max-commission-depth="maxCommissionDepth"
            :self-purchase-enabled="selfPurchaseEnabled"
          />
        </template>
      </div>
    </div>
  </div>
</template>

<style scoped>
.rule-editor-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.header-meta {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.meta-dot {
  color: var(--apple-text-tertiary);
}

.alert-action-row {
  margin-top: 8px;
}

.editor-spin-wrap {
  min-height: 120px;
}

.editor-sections {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.rule-main-card {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.section-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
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

.header-badges {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.initial-status-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
}

.strategy-field {
  display: flex;
  flex-direction: column;
  width: 100%;
}

.field-hint {
  margin-top: 6px;
  color: var(--apple-text-secondary);
  font-size: 12px;
  line-height: 18px;
}

.rate-panels-grid {
  display: grid;
  grid-template-columns: 1fr;
  gap: 16px;
  margin-bottom: 16px;
}

.rate-panels-grid.is-two-col {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}

@media (max-width: 1024px) {
  .rate-panels-grid.is-two-col {
    grid-template-columns: 1fr;
  }
}

.rate-panel {
  padding: 14px 16px;
  border: 1px solid var(--apple-border);
  border-radius: var(--apple-radius-lg);
  background: var(--apple-bg-layout);
}

.rate-panel-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.rate-panel-title {
  display: block;
  color: var(--apple-text);
  font-size: 14px;
  font-weight: 600;
  line-height: 20px;
}

.rate-panel-sub {
  display: block;
  margin-top: 2px;
  color: var(--apple-text-secondary);
  font-size: 12px;
  line-height: 18px;
}

.rate-rows {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.rate-row {
  display: flex;
  align-items: center;
  gap: 8px;
}

.rate-row :deep(.el-input-group__prepend),
.rate-row :deep(.el-input-group__append) {
  padding: 0 10px;
}

.bps-badge {
  min-width: 72px;
  color: var(--apple-text-secondary);
  font-size: 12px;
  text-align: right;
}

.cap-summary-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 14px 16px;
  border: 1px solid var(--apple-border);
  border-radius: var(--apple-radius-lg);
  background: var(--apple-bg-container);
}

.cap-summary-card.is-warning {
  border-color: rgba(255, 149, 0, 0.4);
  background: rgba(255, 149, 0, 0.08);
}

.cap-summary-card.is-danger {
  border-color: rgba(255, 59, 48, 0.4);
  background: rgba(255, 59, 48, 0.08);
}

.cap-title {
  color: var(--apple-text);
  font-size: 14px;
  font-weight: 600;
}

.cap-desc {
  margin-top: 2px;
  color: var(--apple-text-secondary);
  font-size: 12px;
  line-height: 18px;
}

.cap-value {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  flex-shrink: 0;
}

.cap-percent {
  color: var(--apple-text);
  font-size: 20px;
  font-weight: 600;
  line-height: 26px;
}

.cap-summary-card.is-warning .cap-percent {
  color: var(--apple-warning-text);
}

.cap-summary-card.is-danger .cap-percent {
  color: var(--apple-error-text);
}

.cap-bps {
  color: var(--apple-text-secondary);
  font-size: 12px;
}

.create-guide-card {
  background: var(--apple-bg-container);
  border-style: dashed;
}

.guide-title {
  color: var(--apple-text);
  font-size: 14px;
  font-weight: 600;
}

.guide-desc {
  margin: 6px 0 0;
  color: var(--apple-text-secondary);
  font-size: 13px;
  line-height: 20px;
}
</style>
