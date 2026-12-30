<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import MoneyText from '@/components/MoneyText.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import type { StatusBadgeTone } from '@/components/StatusBadge.vue'
import { ApiError } from '@/api/http'
import { getOrderItem, type OrderItemRowView, type OrderStatus } from '@/api/orderSub'
import type { EntityId } from '@/api/types'

const props = defineProps<{
  open: boolean
  itemId: EntityId | null
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
}>()

const STATUS_META: Record<OrderStatus, { label: string; tone: StatusBadgeTone }> = {
  PAID: { label: '已支付', tone: 'info' },
  SHIPPED: { label: '已发货', tone: 'info' },
  RECEIVED: { label: '已收货', tone: 'warning' },
  SETTLED: { label: '已结算', tone: 'success' },
  CLOSED: { label: '已关闭', tone: 'neutral' },
}

const loading = ref(false)
const errorMessage = ref('')
const detail = ref<OrderItemRowView | null>(null)
let requestSeq = 0

const openModel = computed({
  get: () => props.open,
  set: (value: boolean) => emit('update:open', value),
})

const title = computed(() => (detail.value ? `订单行明细 #${detail.value.itemId}` : '订单行明细'))

function statusMeta(status: OrderStatus | string | null | undefined) {
  return (
    STATUS_META[status as OrderStatus] ?? {
      label: status ?? '-',
      tone: 'neutral' as StatusBadgeTone,
    }
  )
}

function formatDateTime(value: string | null | undefined): string {
  if (!value) return '-'
  return value.replace('T', ' ').replace(/\.\d+.*$/, '')
}

async function loadDetail(itemId: EntityId) {
  const seq = ++requestSeq
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await getOrderItem(itemId)
    if (seq !== requestSeq) return
    detail.value = result
  } catch (error) {
    if (seq !== requestSeq) return
    detail.value = null
    errorMessage.value = error instanceof ApiError ? error.message : '加载订单行明细失败'
  } finally {
    if (seq === requestSeq) loading.value = false
  }
}

function handleRetry() {
  if (props.itemId !== null) {
    void loadDetail(props.itemId)
  }
}

watch(
  () => [props.open, props.itemId] as const,
  ([open, itemId]) => {
    if (open && itemId !== null) {
      void loadDetail(itemId)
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
  <el-drawer v-model="openModel" :title="title" size="720px" destroy-on-close>
    <div v-loading="loading" class="drawer-content">
      <div v-if="errorMessage" class="drawer-error">
        <el-alert type="error" show-icon :closable="false" :title="errorMessage" />
        <el-button class="retry-button" @click="handleRetry">重试</el-button>
      </div>

      <template v-else-if="detail">
        <section class="detail-section">
          <h3 class="section-title">订单行信息</h3>
          <el-descriptions border size="small" :column="2">
            <el-descriptions-item label="订单行 ID">
              <span class="tabular-nums">{{ detail.itemId }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="系统订单号">
              <span class="tabular-nums">{{ detail.orderNo }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="外部订单号">
              <span class="tabular-nums">{{ detail.externalOrderNo || '-' }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="渠道编码">
              <span class="tabular-nums">{{ detail.channelCode || '-' }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="外部订单行 ID">
              <span class="tabular-nums">{{ detail.externalItemId || '-' }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="外部 SKU ID">
              <span class="tabular-nums">{{ detail.externalSkuId || '-' }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="外部类目 ID">
              <span class="tabular-nums">{{ detail.externalCategoryId || '-' }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="SKU 名称">
              {{ detail.skuName || '-' }}
            </el-descriptions-item>
            <el-descriptions-item label="购买数量">
              <span class="tabular-nums">{{ detail.quantity }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="行实付金额">
              <MoneyText :cents="detail.paidAmount" />
            </el-descriptions-item>
            <el-descriptions-item label="行分润基数">
              <MoneyText :cents="detail.commissionableAmount" :colorize="false" />
            </el-descriptions-item>
            <el-descriptions-item label="已退数量">
              <span class="tabular-nums">{{ detail.refundedQuantity }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="已退金额">
              <MoneyText :cents="detail.refundedAmount" />
            </el-descriptions-item>
          </el-descriptions>
        </section>

        <section class="detail-section">
          <h3 class="section-title">关联订单信息</h3>
          <el-descriptions border size="small" :column="2">
            <el-descriptions-item label="关联订单 ID">
              <span class="tabular-nums">{{ detail.orderId }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="归因分销商 ID">
              <span class="tabular-nums">{{ detail.distributorId }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="订单状态">
              <StatusBadge
                :tone="statusMeta(detail.orderStatus).tone"
                :label="statusMeta(detail.orderStatus).label"
              />
            </el-descriptions-item>
            <el-descriptions-item label="支付时间">
              <span class="tabular-nums">{{ formatDateTime(detail.paidAt) }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="发货时间">
              <span class="tabular-nums">{{ formatDateTime(detail.shippedAt) }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="确认收货时间">
              <span class="tabular-nums">{{ formatDateTime(detail.receivedAt) }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="实际结算时间">
              <span class="tabular-nums">{{ formatDateTime(detail.settledAt) }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="关闭时间">
              <span class="tabular-nums">{{ formatDateTime(detail.closedAt) }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="订单创建时间">
              <span class="tabular-nums">{{ formatDateTime(detail.orderCreatedAt) }}</span>
            </el-descriptions-item>
          </el-descriptions>
        </section>
      </template>

      <el-empty v-else description="暂无订单行明细" />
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
