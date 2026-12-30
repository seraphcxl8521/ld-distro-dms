<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import MoneyText from '@/components/MoneyText.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import type { StatusBadgeTone } from '@/components/StatusBadge.vue'
import { ApiError } from '@/api/http'
import {
  getReverseOrder,
  type ReverseOrderStatus,
  type ReverseOrderSummaryView,
  type ReverseType,
} from '@/api/orderSub'
import type { EntityId } from '@/api/types'

const props = defineProps<{
  open: boolean
  reverseOrderId: EntityId | null
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
}>()

const STATUS_META: Record<ReverseOrderStatus, { label: string; tone: StatusBadgeTone }> = {
  PROCESSING: { label: '处理中', tone: 'warning' },
  REFUNDED: { label: '已退款', tone: 'success' },
  CLOSED: { label: '已关闭', tone: 'neutral' },
}

const TYPE_LABELS: Record<ReverseType, string> = {
  REFUND_ONLY: '仅退款',
  RETURN_REFUND: '退货退款',
}

const loading = ref(false)
const errorMessage = ref('')
const detail = ref<ReverseOrderSummaryView | null>(null)
let requestSeq = 0

const openModel = computed({
  get: () => props.open,
  set: (value: boolean) => emit('update:open', value),
})

const title = computed(() =>
  detail.value ? `逆向订单明细 #${detail.value.reverseOrderId}` : '逆向订单明细',
)

function statusMeta(status: ReverseOrderStatus | string | null | undefined) {
  return (
    STATUS_META[status as ReverseOrderStatus] ?? {
      label: status ?? '-',
      tone: 'neutral' as StatusBadgeTone,
    }
  )
}

function typeLabel(type: ReverseType | string | null | undefined) {
  return TYPE_LABELS[type as ReverseType] ?? (type || '-')
}

function formatDateTime(value: string | null | undefined): string {
  if (!value) return '-'
  return value.replace('T', ' ').replace(/\.\d+.*$/, '')
}

async function loadDetail(reverseOrderId: EntityId) {
  const seq = ++requestSeq
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await getReverseOrder(reverseOrderId)
    if (seq !== requestSeq) return
    detail.value = result
  } catch (error) {
    if (seq !== requestSeq) return
    detail.value = null
    errorMessage.value = error instanceof ApiError ? error.message : '加载逆向订单明细失败'
  } finally {
    if (seq === requestSeq) loading.value = false
  }
}

function handleRetry() {
  if (props.reverseOrderId !== null) {
    void loadDetail(props.reverseOrderId)
  }
}

watch(
  () => [props.open, props.reverseOrderId] as const,
  ([open, reverseOrderId]) => {
    if (open && reverseOrderId !== null) {
      void loadDetail(reverseOrderId)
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
  <el-drawer v-model="openModel" :title="title" size="680px" destroy-on-close>
    <div v-loading="loading" class="drawer-content">
      <div v-if="errorMessage" class="drawer-error">
        <el-alert type="error" show-icon :closable="false" :title="errorMessage" />
        <el-button class="retry-button" @click="handleRetry">重试</el-button>
      </div>

      <template v-else-if="detail">
        <section class="detail-section">
          <h3 class="section-title">逆向订单信息</h3>
          <el-descriptions border size="small" :column="2">
            <el-descriptions-item label="逆向订单 ID">
              <span class="tabular-nums">{{ detail.reverseOrderId }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="系统逆向单号">
              <span class="tabular-nums">{{ detail.reverseNo }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="外部售后单号">
              <span class="tabular-nums">{{ detail.externalReverseNo || '-' }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="关联订单 ID">
              <span class="tabular-nums">{{ detail.orderId }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="分销商 ID">
              <span class="tabular-nums">{{ detail.distributorId || '-' }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="逆向类型">
              {{ typeLabel(detail.reverseType) }}
            </el-descriptions-item>
            <el-descriptions-item label="状态">
              <StatusBadge
                :tone="statusMeta(detail.status).tone"
                :label="statusMeta(detail.status).label"
              />
            </el-descriptions-item>
            <el-descriptions-item label="退款金额">
              <MoneyText :cents="detail.refundAmount" />
            </el-descriptions-item>
            <el-descriptions-item label="是否含行明细">
              {{ detail.hasItemDetail ? '是' : '否' }}
            </el-descriptions-item>
            <el-descriptions-item label="售后申请时间">
              <span class="tabular-nums">{{ formatDateTime(detail.appliedAt) }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="退款完成时间">
              <span class="tabular-nums">{{ formatDateTime(detail.refundedAt) }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="关闭时间">
              <span class="tabular-nums">{{ formatDateTime(detail.closedAt) }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="创建时间">
              <span class="tabular-nums">{{ formatDateTime(detail.createdAt) }}</span>
            </el-descriptions-item>
          </el-descriptions>
        </section>
      </template>

      <el-empty v-else description="暂无逆向订单明细" />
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
