<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { message } from 'ant-design-vue'
import {
  ArrowDownOutlined,
  ArrowUpOutlined,
  DeleteOutlined,
  ExperimentOutlined,
  PlusOutlined,
  ReloadOutlined,
} from '@ant-design/icons-vue'
import {
  simulateCommissionRule,
  type CommissionType,
  type SimulateCommissionLineResponse,
  type SimulateCommissionResponse,
} from '@/api/commissionRuleEditor'
import { ApiError } from '@/api/http'
import MoneyText from '@/components/MoneyText.vue'
import PercentText from '@/components/PercentText.vue'
import StatusBadge, { type StatusBadgeTone } from '@/components/StatusBadge.vue'
import { formatBpsToPercent, parseYuanToCents } from '@/utils/format'

interface ChainNodeRow {
  uid: number
  distributorId: string
  tierLevel: string
}

interface Props {
  /** 已保存的分润规则 ID */
  ruleId: number | string
  /** 当前规则版本号 */
  ruleVersion?: number
  /** 主表单是否存在未保存变更 */
  hasUnsavedChanges?: boolean
  /** 租户最大分润深度（可选参考） */
  maxCommissionDepth?: number | null
  /** 租户自购返佣开关（可选参考） */
  selfPurchaseEnabled?: boolean | null
}

const props = withDefaults(defineProps<Props>(), {
  ruleVersion: undefined,
  hasUnsavedChanges: false,
  maxCommissionDepth: null,
  selfPurchaseEnabled: null,
})

const DECIMAL_2_RE = /^\d+(?:\.\d{1,2})?$/
const POSITIVE_INT_RE = /^[1-9]\d*$/

let nodeSeed = 10

function createDefaultChain(): ChainNodeRow[] {
  return [
    { uid: ++nodeSeed, distributorId: '1001', tierLevel: '1' },
    { uid: ++nodeSeed, distributorId: '1002', tierLevel: '2' },
    { uid: ++nodeSeed, distributorId: '1003', tierLevel: '3' },
  ]
}

const formState = reactive<{
  amountYuan: string
  quantity: string
  externalSkuId: string
  externalCategoryId: string
  selfPurchase: boolean
  chain: ChainNodeRow[]
}>({
  amountYuan: '100.00',
  quantity: '1',
  externalSkuId: '',
  externalCategoryId: '',
  selfPurchase: false,
  chain: createDefaultChain(),
})

const simulating = ref(false)
const formError = ref('')
const result = ref<SimulateCommissionResponse | null>(null)
const lastBaseCents = ref<number>(0)

const COMMISSION_TYPE_META: Record<CommissionType, { label: string; tone: StatusBadgeTone }> = {
  DIRECT: { label: '直推分润', tone: 'info' },
  INDIRECT: { label: '间推分润', tone: 'neutral' },
  TIER_DIFF: { label: '等级极差', tone: 'warning' },
}

const resultColumns = [
  { title: '受益分销商 ID', dataIndex: 'beneficiaryDistributorId', key: 'beneficiaryDistributorId', width: 130 },
  { title: '分润类型', key: 'commissionType', width: 108 },
  { title: '层级深度', dataIndex: 'depthLevel', key: 'depthLevel', width: 88, align: 'center' as const },
  { title: '计算模式', key: 'calculationMode', width: 112 },
  { title: '分润基数', key: 'commissionableAmountCents', width: 118, align: 'right' as const },
  { title: '适用比例', key: 'rateBps', width: 108, align: 'right' as const },
  { title: '预计分润', key: 'commissionAmountCents', width: 120, align: 'right' as const },
]

/** 使用 BigInt 纯整数计算综合有效佣金率（万分比），避免浮点误差 */
const effectiveTotalRateText = computed(() => {
  if (!result.value) return '-'
  if (lastBaseCents.value <= 0) return '0.00%'
  const bps = Number((BigInt(result.value.totalCommissionCents) * 10000n) / BigInt(lastBaseCents.value))
  return formatBpsToPercent(bps)
})

const previewBaseCentsText = computed(() => {
  const trimmed = formState.amountYuan.trim()
  if (!DECIMAL_2_RE.test(trimmed)) return '-'
  return `${parseYuanToCents(trimmed)} 分`
})

function addNode() {
  const last = formState.chain[formState.chain.length - 1]
  const nextId = last && POSITIVE_INT_RE.test(last.distributorId) ? Number(last.distributorId) + 1 : 1001
  const nextTier = last && POSITIVE_INT_RE.test(last.tierLevel) ? Number(last.tierLevel) + 1 : 1
  formState.chain.push({
    uid: ++nodeSeed,
    distributorId: String(nextId),
    tierLevel: String(nextTier),
  })
}

function removeNode(uid: number) {
  formState.chain = formState.chain.filter((item) => item.uid !== uid)
}

function moveNode(index: number, delta: -1 | 1) {
  const target = index + delta
  if (target < 0 || target >= formState.chain.length) return
  const list = [...formState.chain]
  const [moved] = list.splice(index, 1)
  list.splice(target, 0, moved)
  formState.chain = list
}

function resetSampleChain() {
  formState.chain = createDefaultChain()
}

async function handleSimulate() {
  formError.value = ''
  const amountText = formState.amountYuan.trim()
  if (!DECIMAL_2_RE.test(amountText)) {
    formError.value = '分润基数必须为非负金额，且最多保留两位小数'
    return
  }
  const commissionableAmountCents = parseYuanToCents(amountText)

  const qtyText = formState.quantity.trim()
  if (!POSITIVE_INT_RE.test(qtyText)) {
    formError.value = '购买数量必须为大于等于 1 的正整数'
    return
  }
  const quantity = Number.parseInt(qtyText, 10)

  const attributionChain: Array<{ distributorId: number; tierLevel: number }> = []
  for (let i = 0; i < formState.chain.length; i += 1) {
    const node = formState.chain[i]
    if (!POSITIVE_INT_RE.test(node.distributorId.trim())) {
      formError.value = `归因节点 D${i} 的分销商 ID 必须为正整数`
      return
    }
    if (!POSITIVE_INT_RE.test(node.tierLevel.trim())) {
      formError.value = `归因节点 D${i} 的等级序号必须为大于等于 1 的正整数`
      return
    }
    attributionChain.push({
      distributorId: Number.parseInt(node.distributorId.trim(), 10),
      tierLevel: Number.parseInt(node.tierLevel.trim(), 10),
    })
  }

  simulating.value = true
  try {
    const response = await simulateCommissionRule(props.ruleId, {
      externalSkuId: formState.externalSkuId.trim() || null,
      externalCategoryId: formState.externalCategoryId.trim() || null,
      quantity,
      commissionableAmountCents,
      selfPurchase: formState.selfPurchase,
      attributionChain,
    })
    lastBaseCents.value = commissionableAmountCents
    result.value = response
  } catch (error) {
    const text = error instanceof ApiError ? error.message : '在线试算失败，请稍后重试'
    formError.value = text
    message.error(text)
  } finally {
    simulating.value = false
  }
}
</script>

<template>
  <section class="apple-card simulate-section">
    <div class="section-header">
      <div>
        <h2 class="section-title">交互式在线试算</h2>
        <p class="section-desc">
          基于当前已保存规则{{ props.ruleVersion ? `（v${props.ruleVersion}）` : '' }}与覆盖配置进行纯内存试算，不落库、不影响历史订单。
        </p>
      </div>
      <a-space v-if="props.maxCommissionDepth !== null || props.selfPurchaseEnabled !== null" :size="8">
        <StatusBadge
          v-if="props.maxCommissionDepth !== null"
          tone="neutral"
          :label="`租户深度上限 ${props.maxCommissionDepth} 级`"
        />
        <StatusBadge
          v-if="props.selfPurchaseEnabled !== null"
          :tone="props.selfPurchaseEnabled ? 'success' : 'neutral'"
          :label="props.selfPurchaseEnabled ? '租户已开启自购返佣' : '租户已关闭自购返佣'"
        />
      </a-space>
    </div>

    <a-alert
      v-if="props.hasUnsavedChanges"
      type="warning"
      show-icon
      message="主规则表单存在未保存的修改，试算将使用后端已保存的规则版本执行；如需试算新配置请先保存规则。"
    />

    <a-alert v-if="formError" type="error" show-icon :message="formError" />

    <div class="simulate-grid">
      <div class="simulate-form-panel">
        <a-form layout="vertical">
          <a-row :gutter="12">
            <a-col :span="14">
              <a-form-item label="分润基数 / 实付金额（元）" required>
                <a-input v-model:value="formState.amountYuan" addon-before="¥" placeholder="100.00" />
                <div class="field-sub tabular-nums">后端整型分：{{ previewBaseCentsText }}</div>
              </a-form-item>
            </a-col>
            <a-col :span="10">
              <a-form-item label="购买数量" required>
                <a-input v-model:value="formState.quantity" addon-after="件" placeholder="1" />
              </a-form-item>
            </a-col>
          </a-row>

          <a-row :gutter="12">
            <a-col :span="12">
              <a-form-item label="外部 SKU 编码（选填）">
                <a-input v-model:value="formState.externalSkuId" placeholder="命中 SKU 覆盖时填写" allow-clear />
              </a-form-item>
            </a-col>
            <a-col :span="12">
              <a-form-item label="外部类目编码（选填）">
                <a-input
                  v-model:value="formState.externalCategoryId"
                  placeholder="命中类目覆盖时填写"
                  allow-clear
                />
              </a-form-item>
            </a-col>
          </a-row>

          <a-form-item label="是否分销商自购订单">
            <div class="switch-row">
              <a-switch v-model:checked="formState.selfPurchase" />
              <span class="switch-hint">
                {{
                  formState.selfPurchase
                    ? '自购订单：若租户关闭自购返佣，有效归因起点将顺延至直属上级 D1'
                    : '非自购订单：有效归因起点为下单归因分销商 D0'
                }}
              </span>
            </div>
          </a-form-item>

          <div class="chain-box">
            <div class="chain-head">
              <div>
                <span class="chain-title">模拟归因链路（由近及远 D0 → DN）</span>
              </div>
              <a-space :size="6">
                <a-button size="small" @click="resetSampleChain">
                  <template #icon><ReloadOutlined /></template>
                  示例链路
                </a-button>
                <a-button size="small" type="dashed" @click="addNode">
                  <template #icon><PlusOutlined /></template>
                  添加节点
                </a-button>
              </a-space>
            </div>

            <div v-if="formState.chain.length === 0" class="chain-empty">
              当前归因链为空，试算将返回 0 条分润明细。
            </div>

            <div v-else class="chain-list">
              <div v-for="(node, index) in formState.chain" :key="node.uid" class="chain-row">
                <span class="node-tag tabular-nums">D{{ index }}</span>
                <a-input
                  v-model:value="node.distributorId"
                  size="small"
                  addon-before="ID"
                  style="flex: 1"
                  placeholder="1001"
                />
                <a-input
                  v-model:value="node.tierLevel"
                  size="small"
                  addon-before="等级 L"
                  style="width: 124px"
                  placeholder="1"
                />
                <a-space :size="2">
                  <a-button
                    type="text"
                    size="small"
                    :disabled="index === 0"
                    title="上移"
                    @click="moveNode(index, -1)"
                  >
                    <template #icon><ArrowUpOutlined /></template>
                  </a-button>
                  <a-button
                    type="text"
                    size="small"
                    :disabled="index === formState.chain.length - 1"
                    title="下移"
                    @click="moveNode(index, 1)"
                  >
                    <template #icon><ArrowDownOutlined /></template>
                  </a-button>
                  <a-button type="text" size="small" danger title="移除" @click="removeNode(node.uid)">
                    <template #icon><DeleteOutlined /></template>
                  </a-button>
                </a-space>
              </div>
            </div>
          </div>

          <a-button type="primary" block size="large" :loading="simulating" @click="handleSimulate">
            <template #icon><ExperimentOutlined /></template>
            执行在线试算
          </a-button>
        </a-form>
      </div>

      <div class="simulate-result-panel">
        <div v-if="!result" class="result-placeholder">
          <ExperimentOutlined class="placeholder-icon" />
          <div class="placeholder-title">等待执行试算</div>
          <p class="placeholder-desc">
            在左侧输入分润基数、数量、SKU/类目编码与归因链路后点击「执行在线试算」，即可实时查看各级分润明细与合计金额。
          </p>
        </div>

        <template v-else>
          <div class="kpi-grid">
            <div class="kpi-card">
              <span class="kpi-label">预计分润合计</span>
              <div class="kpi-value">
                <MoneyText :cents="result.totalCommissionCents" :colorize="result.totalCommissionCents > 0" />
              </div>
            </div>
            <div class="kpi-card">
              <span class="kpi-label">占分润基数比例</span>
              <div class="kpi-value tabular-nums">{{ effectiveTotalRateText }}</div>
            </div>
            <div class="kpi-card">
              <span class="kpi-label">产生分润明细</span>
              <div class="kpi-value tabular-nums">{{ result.lines.length }} 条</div>
            </div>
          </div>

          <a-alert
            v-if="result.lines.length === 0"
            type="info"
            show-icon
            message="本次试算未产生分润明细"
            description="可能命中了「不参与分润」的覆盖规则、归因链为空、自购关闭且无上级，或按向下取整后分润金额为 0 分。"
          />

          <a-table
            v-else
            class="apple-table"
            :columns="resultColumns"
            :data-source="result.lines"
            :pagination="false"
            :row-key="
              (row: SimulateCommissionLineResponse, idx?: number) =>
                `${row.beneficiaryDistributorId}-${row.commissionType}-${idx ?? 0}`
            "
            size="small"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'beneficiaryDistributorId'">
                <span class="tabular-nums">#{{ record.beneficiaryDistributorId }}</span>
              </template>

              <template v-else-if="column.key === 'commissionType'">
                <StatusBadge
                  :tone="COMMISSION_TYPE_META[record.commissionType as CommissionType]?.tone ?? 'neutral'"
                  :label="COMMISSION_TYPE_META[record.commissionType as CommissionType]?.label ?? record.commissionType"
                />
              </template>

              <template v-else-if="column.key === 'depthLevel'">
                <span class="tabular-nums">第 {{ record.depthLevel }} 级</span>
              </template>

              <template v-else-if="column.key === 'calculationMode'">
                <span class="mode-text">
                  {{ record.calculationMode === 'FIXED_AMOUNT' ? '按件固定' : '万分比比例' }}
                </span>
              </template>

              <template v-else-if="column.key === 'commissionableAmountCents'">
                <MoneyText :cents="record.commissionableAmountCents" :colorize="false" />
              </template>

              <template v-else-if="column.key === 'rateBps'">
                <span v-if="record.calculationMode === 'FIXED_AMOUNT'" class="mode-text">按件固定</span>
                <PercentText v-else :bps="record.rateBps" />
              </template>

              <template v-else-if="column.key === 'commissionAmountCents'">
                <strong class="commission-amount">
                  <MoneyText :cents="record.commissionAmountCents" :colorize="true" />
                </strong>
              </template>
            </template>

            <template #summary>
              <a-table-summary fixed>
                <a-table-summary-row>
                  <a-table-summary-cell :index="0" :col-span="6">
                    <strong>合计预计分润</strong>
                  </a-table-summary-cell>
                  <a-table-summary-cell :index="6" align="right">
                    <strong>
                      <MoneyText :cents="result.totalCommissionCents" :colorize="result.totalCommissionCents > 0" />
                    </strong>
                  </a-table-summary-cell>
                </a-table-summary-row>
              </a-table-summary>
            </template>
          </a-table>
        </template>
      </div>
    </div>
  </section>
</template>

<style scoped>
.simulate-section {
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

.simulate-grid {
  display: grid;
  grid-template-columns: minmax(340px, 420px) minmax(0, 1fr);
  gap: 20px;
  align-items: start;
}

@media (max-width: 1120px) {
  .simulate-grid {
    grid-template-columns: 1fr;
  }
}

.simulate-form-panel {
  padding: 16px;
  border: 1px solid var(--apple-border);
  border-radius: var(--apple-radius-lg);
  background: var(--apple-bg-layout);
}

.field-sub {
  margin-top: 4px;
  color: var(--apple-text-secondary);
  font-size: 12px;
}

.switch-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.switch-hint {
  color: var(--apple-text-secondary);
  font-size: 12px;
  line-height: 18px;
}

.chain-box {
  margin-bottom: 16px;
  padding: 12px;
  border: 1px solid var(--apple-border);
  border-radius: var(--apple-radius);
  background: var(--apple-bg-container);
}

.chain-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 10px;
}

.chain-title {
  color: var(--apple-text);
  font-size: 13px;
  font-weight: 500;
}

.chain-empty {
  padding: 10px 0;
  color: var(--apple-text-tertiary);
  font-size: 12px;
  text-align: center;
}

.chain-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.chain-row {
  display: flex;
  align-items: center;
  gap: 6px;
}

.node-tag {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 32px;
  height: 24px;
  border-radius: 6px;
  background: rgba(0, 113, 227, 0.12);
  color: var(--apple-primary);
  font-size: 12px;
  font-weight: 600;
}

.simulate-result-panel {
  display: flex;
  flex-direction: column;
  gap: 14px;
  min-width: 0;
}

.result-placeholder {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  min-height: 300px;
  padding: 32px 24px;
  border: 1px dashed var(--apple-border-strong);
  border-radius: var(--apple-radius-lg);
  background: #fbfbfd;
  text-align: center;
}

.placeholder-icon {
  font-size: 28px;
  color: var(--apple-primary);
  margin-bottom: 10px;
}

.placeholder-title {
  color: var(--apple-text);
  font-size: 15px;
  font-weight: 600;
}

.placeholder-desc {
  max-width: 360px;
  margin: 6px 0 0;
  color: var(--apple-text-secondary);
  font-size: 13px;
  line-height: 20px;
}

.kpi-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}

.kpi-card {
  padding: 14px 16px;
  border: 1px solid var(--apple-border);
  border-radius: var(--apple-radius-lg);
  background: #fbfbfd;
}

.kpi-label {
  display: block;
  color: var(--apple-text-secondary);
  font-size: 12px;
  line-height: 18px;
}

.kpi-value {
  margin-top: 6px;
  color: var(--apple-text);
  font-size: 20px;
  font-weight: 600;
  line-height: 28px;
}

.mode-text {
  color: var(--apple-text-secondary);
  font-size: 12px;
}

.commission-amount {
  font-weight: 600;
}
</style>
