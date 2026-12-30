<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import {
  COMMISSION_STATUS_LABELS,
  COMMISSION_TYPE_LABELS,
  REVERSAL_SOURCE_STATUS_LABELS,
  getCommissionRecordDetail,
  type CommissionRecordDetailView,
  type CommissionReversalView,
  type CommissionStatus,
  type ReversalSourceStatus,
} from '@/api/commissionRecord'
import { ApiError } from '@/api/http'
import MoneyText from '@/components/MoneyText.vue'
import PercentText from '@/components/PercentText.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import type { StatusBadgeTone } from '@/components/StatusBadge.vue'
import { formatLocalDateTime } from '@/utils/time'
import type { EntityId } from '@/api/types'

interface Props {
  open: boolean
  recordId: EntityId | null
}

const props = defineProps<Props>()

const emit = defineEmits<{
  'update:open': [value: boolean]
}>()

const STATUS_TONE: Record<CommissionStatus, StatusBadgeTone> = {
  PENDING: 'warning',
  SETTLED: 'success',
  FULLY_REVERSED: 'error',
}

const REVERSAL_TONE: Record<ReversalSourceStatus, StatusBadgeTone> = {
  FROZEN: 'warning',
  SETTLED: 'info',
}

const loading = ref(false)
const errorMessage = ref('')
const detail = ref<CommissionRecordDetailView | null>(null)
let requestSeq = 0

const openModel = computed({
  get: () => props.open,
  set: (value: boolean) => emit('update:open', value),
})

const title = computed(() => (detail.value ? `分润明细详情 #${detail.value.record.id}` : '分润明细详情'))

function formatDateTime(value: string | null | undefined): string {
  if (!value) return '-'
  return formatLocalDateTime(new Date(value)).replace('T', ' ') || value
}

async function loadDetail(recordId: EntityId) {
  const seq = ++requestSeq
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await getCommissionRecordDetail(recordId)
    if (seq !== requestSeq) return
    detail.value = result
  } catch (error) {
    if (seq !== requestSeq) return
    detail.value = null
    errorMessage.value = error instanceof ApiError ? error.message : '加载分润明细详情失败'
  } finally {
    if (seq === requestSeq) {
      loading.value = false
    }
  }
}

function handleRetry() {
  if (props.recordId !== null) {
    void loadDetail(props.recordId)
  }
}

function sourceLabel(record: CommissionReversalView): string {
  return REVERSAL_SOURCE_STATUS_LABELS[record.sourceStatus] ?? record.sourceStatus
}

watch(
  () => [props.open, props.recordId] as const,
  ([open, recordId]) => {
    if (open && recordId !== null) {
      void loadDetail(recordId)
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
  <el-drawer
    v-model="openModel"
    :title="title"
    size="840px"
    body-class="commission-record-drawer-body"
    destroy-on-close
  >
    <div v-loading="loading" class="drawer-content">
      <div v-if="errorMessage" class="drawer-error">
        <el-alert type="error" show-icon :closable="false" :title="errorMessage" />
        <el-button class="retry-button" @click="handleRetry">重试</el-button>
      </div>

      <template v-else-if="detail">
        <section class="detail-section">
          <h3 class="section-title">关联单据与受益方</h3>
          <el-descriptions border size="small" :column="2">
            <el-descriptions-item label="关联分销订单 ID">
              <span class="tabular-nums">{{ detail.record.orderId }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="订单行 ID">
              <span class="tabular-nums">{{ detail.record.orderItemId }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="受益分销商 ID">
              <span class="tabular-nums">{{ detail.record.beneficiaryDistributorId }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="分润明细 ID">
              <span class="tabular-nums">{{ detail.record.id }}</span>
            </el-descriptions-item>
          </el-descriptions>
        </section>

        <section class="detail-section">
          <h3 class="section-title">命中规则 / 覆盖快照</h3>
          <el-descriptions border size="small" :column="2">
            <el-descriptions-item label="分润类型">
              {{ COMMISSION_TYPE_LABELS[detail.record.commissionType] ?? detail.record.commissionType }}
            </el-descriptions-item>
            <el-descriptions-item label="层级深度">
              <span class="tabular-nums">{{ detail.record.depthLevel }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="分润基数">
              <MoneyText :cents="detail.record.commissionableAmount" />
            </el-descriptions-item>
            <el-descriptions-item label="分润比例">
              <PercentText :bps="detail.record.rateBps" />
            </el-descriptions-item>
            <el-descriptions-item label="分润金额">
              <MoneyText :cents="detail.record.commissionAmount" />
            </el-descriptions-item>
            <el-descriptions-item label="累计已冲正金额">
              <MoneyText :cents="detail.record.reversedAmount" />
            </el-descriptions-item>
            <el-descriptions-item label="分润状态">
              <StatusBadge
                :tone="STATUS_TONE[detail.record.status]"
                :label="COMMISSION_STATUS_LABELS[detail.record.status] ?? detail.record.status"
              />
            </el-descriptions-item>
          </el-descriptions>
          <p class="section-hint">
            明细固化计算时命中的分润类型、层级深度与分润比例快照；规则与覆盖明细不随历史订单变动。
          </p>
        </section>

        <section class="detail-section">
          <h3 class="section-title">结算与冲正时间节点</h3>
          <el-descriptions border size="small" :column="2">
            <el-descriptions-item label="生成时间">
              <span class="tabular-nums">{{ formatDateTime(detail.record.createdAt) }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="结算完成时间">
              <span class="tabular-nums">{{ formatDateTime(detail.record.settledAt) }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="全额冲正时间">
              <span class="tabular-nums">{{ formatDateTime(detail.record.reversedAt) }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="更新时间">
              <span class="tabular-nums">{{ formatDateTime(detail.record.updatedAt) }}</span>
            </el-descriptions-item>
          </el-descriptions>
        </section>

        <section class="detail-section">
          <h3 class="section-title">关联分润冲正流水</h3>
          <el-table class="apple-table" size="small" :data="detail.reversals" row-key="id">
            <el-table-column label="冲正流水 ID" width="120">
              <template #default="{ row }">
                <span class="tabular-nums">{{ row.id }}</span>
              </template>
            </el-table-column>
            <el-table-column label="逆向订单 ID" width="120">
              <template #default="{ row }">
                <span class="tabular-nums">{{ row.reverseOrderId }}</span>
              </template>
            </el-table-column>
            <el-table-column label="冲正金额" width="130">
              <template #default="{ row }">
                <MoneyText :cents="row.reversalAmount" />
              </template>
            </el-table-column>
            <el-table-column label="冲正来源状态" width="150">
              <template #default="{ row }">
                <StatusBadge
                  :tone="REVERSAL_TONE[row.sourceStatus as ReversalSourceStatus]"
                  :label="sourceLabel(row as CommissionReversalView)"
                />
              </template>
            </el-table-column>
            <el-table-column label="冲正时间" width="180">
              <template #default="{ row }">
                <span class="tabular-nums">{{ formatDateTime(row.createdAt) }}</span>
              </template>
            </el-table-column>
            <template #empty>
              <el-empty description="该分润明细暂无冲正流水" />
            </template>
          </el-table>
        </section>
      </template>

      <el-empty v-else description="暂无分润明细详情" />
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

<style>
.commission-record-drawer-body {
  padding: 20px 24px;
}
</style>
