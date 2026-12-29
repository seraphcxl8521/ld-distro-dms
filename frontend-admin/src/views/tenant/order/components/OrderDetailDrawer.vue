<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { message } from 'ant-design-vue'
import { ApiError } from '@/api/http'
import { getTenantOrderDetail, type OrderDetail } from '@/api/order'
import MoneyText from '@/components/MoneyText.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import type { EntityId } from '@/api/types'

type StatusBadgeTone = 'success' | 'warning' | 'error' | 'info' | 'neutral'
type OrderStatusValue = 'PAID' | 'SHIPPED' | 'RECEIVED' | 'SETTLED' | 'CLOSED'
type ReverseStatusValue = 'PROCESSING' | 'REFUNDED' | 'CLOSED'
type ReverseTypeValue = 'REFUND_ONLY' | 'RETURN_REFUND'

const ORDER_STATUS_META: Record<OrderStatusValue, { label: string; tone: StatusBadgeTone }> = {
  PAID: { label: '已支付', tone: 'info' },
  SHIPPED: { label: '已发货', tone: 'info' },
  RECEIVED: { label: '已收货', tone: 'warning' },
  SETTLED: { label: '已结算', tone: 'success' },
  CLOSED: { label: '已关闭', tone: 'neutral' },
}

const REVERSE_STATUS_META: Record<ReverseStatusValue, { label: string; tone: StatusBadgeTone }> = {
  PROCESSING: { label: '处理中', tone: 'warning' },
  REFUNDED: { label: '已退款', tone: 'success' },
  CLOSED: { label: '已关闭', tone: 'neutral' },
}

const REVERSE_TYPE_LABELS: Record<ReverseTypeValue, string> = {
  REFUND_ONLY: '仅退款',
  RETURN_REFUND: '退货退款',
}

const DISTRIBUTOR_STATUS_LABELS: Record<string, string> = {
  PENDING: '待审核',
  ACTIVE: '正常',
  REJECTED: '已拒绝',
  FROZEN: '已冻结',
  TERMINATED: '已清退',
}

function orderStatusMeta(status?: string | null) {
  return (
    ORDER_STATUS_META[(status ?? '') as OrderStatusValue] ?? {
      label: status ?? '-',
      tone: 'neutral' as StatusBadgeTone,
    }
  )
}

function reverseStatusMeta(status?: string | null) {
  return (
    REVERSE_STATUS_META[(status ?? '') as ReverseStatusValue] ?? {
      label: status ?? '-',
      tone: 'neutral' as StatusBadgeTone,
    }
  )
}

function reverseTypeLabel(type?: string | null) {
  return REVERSE_TYPE_LABELS[(type ?? '') as ReverseTypeValue] ?? (type ?? '-')
}

function distributorStatusLabel(status?: string | null) {
  return status ? (DISTRIBUTOR_STATUS_LABELS[status] ?? status) : '-'
}

function formatOrderDateTime(value?: string | null) {
  if (!value) return '-'
  return value.replace('T', ' ').replace(/\.\d+.*$/, '')
}

interface Props {
  open: boolean
  orderId: EntityId | null
}

const props = defineProps<Props>()

const emit = defineEmits<{
  'update:open': [value: boolean]
}>()

const loading = ref(false)
const errorMessage = ref('')
const detail = ref<OrderDetail | null>(null)
let requestSeq = 0

const order = computed(() => detail.value?.order ?? null)
const items = computed(() => detail.value?.items ?? [])
const attribution = computed(() => detail.value?.attributionSnapshot ?? null)
const reverseOrders = computed(() => detail.value?.reverseOrders ?? [])
const chain = computed(() => {
  const list = attribution.value?.chain ?? []
  return [...list].sort((a, b) => a.level - b.level)
})

const itemColumns = [
  { title: '外部订单行ID', dataIndex: 'externalItemId', key: 'externalItemId', width: 140, ellipsis: true },
  { title: '外部SKU ID', dataIndex: 'externalSkuId', key: 'externalSkuId', width: 130, ellipsis: true },
  { title: 'SKU名称', dataIndex: 'skuName', key: 'skuName', width: 180, ellipsis: true },
  { title: '数量', dataIndex: 'quantity', key: 'quantity', width: 70, align: 'right' },
  { title: '行实付金额', dataIndex: 'paidAmount', key: 'paidAmount', width: 120, align: 'right' },
  { title: '行分润基数', dataIndex: 'commissionableAmount', key: 'commissionableAmount', width: 120, align: 'right' },
  { title: '已退数量', dataIndex: 'refundedQuantity', key: 'refundedQuantity', width: 90, align: 'right' },
  { title: '已退金额', dataIndex: 'refundedAmount', key: 'refundedAmount', width: 110, align: 'right' },
  { title: '创建时间', dataIndex: 'createdAt', key: 'createdAt', width: 160 },
]

const chainColumns = [
  { title: '分销商ID', dataIndex: 'distributorId', key: 'distributorId', width: 110 },
  { title: '链路层级', dataIndex: 'level', key: 'level', width: 100 },
  { title: '等级ID', dataIndex: 'tierId', key: 'tierId', width: 100 },
  { title: '等级层级', dataIndex: 'tierLevel', key: 'tierLevel', width: 100 },
  { title: '快照状态', dataIndex: 'status', key: 'status', width: 100 },
]

const reverseColumns = [
  { title: '逆向单号', dataIndex: 'reverseNo', key: 'reverseNo', width: 160, ellipsis: true },
  { title: '外部售后单号', dataIndex: 'externalReverseNo', key: 'externalReverseNo', width: 150, ellipsis: true },
  { title: '类型', dataIndex: 'reverseType', key: 'reverseType', width: 100 },
  { title: '状态', dataIndex: 'status', key: 'status', width: 90 },
  { title: '退款金额', dataIndex: 'refundAmount', key: 'refundAmount', width: 110, align: 'right' },
  { title: '退款完成时间', dataIndex: 'refundedAt', key: 'refundedAt', width: 160 },
]

function resetState() {
  detail.value = null
  errorMessage.value = ''
}

async function loadDetail(orderId: EntityId) {
  const seq = ++requestSeq
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await getTenantOrderDetail(orderId)
    if (seq !== requestSeq) return
    detail.value = result
  } catch (error) {
    if (seq !== requestSeq) return
    detail.value = null
    errorMessage.value = error instanceof ApiError ? error.message : '订单详情加载失败，请稍后重试'
    message.error(errorMessage.value)
  } finally {
    if (seq === requestSeq) {
      loading.value = false
    }
  }
}

function handleClose() {
  requestSeq += 1
  loading.value = false
  emit('update:open', false)
}

function handleRetry() {
  if (props.orderId != null) {
    void loadDetail(props.orderId)
  }
}

watch(
  [() => props.open, () => props.orderId],
  ([open, orderId]) => {
    if (open && orderId != null) {
      resetState()
      void loadDetail(orderId)
    } else if (!open) {
      requestSeq += 1
      loading.value = false
    }
  },
  { immediate: true },
)
</script>

<template>
  <a-drawer
    :open="props.open"
    title="分销订单详情"
    width="780"
    placement="right"
    :body-style="{ padding: '16px 20px' }"
    @close="handleClose"
  >
    <a-spin :spinning="loading">
      <div v-if="errorMessage && !detail" class="detail-error">
        <a-alert type="error" :message="errorMessage" show-icon />
        <div class="detail-error-actions">
          <a-button type="primary" @click="handleRetry">重新加载</a-button>
        </div>
      </div>

      <div v-else-if="order" class="detail-body">
        <section class="detail-section">
          <h3 class="section-title">订单主信息</h3>
          <a-descriptions :column="2" size="small" bordered>
            <a-descriptions-item label="订单ID">
              <span class="tabular-nums">{{ order.orderId }}</span>
            </a-descriptions-item>
            <a-descriptions-item label="系统订单号">
              <span class="tabular-nums">{{ order.orderNo }}</span>
            </a-descriptions-item>
            <a-descriptions-item label="外部订单号">
              <span class="tabular-nums">{{ order.externalOrderNo || '-' }}</span>
            </a-descriptions-item>
            <a-descriptions-item label="渠道编码">
              <span class="tabular-nums">{{ order.channelCode || '-' }}</span>
            </a-descriptions-item>
            <a-descriptions-item label="归因分销商ID">
              <span class="tabular-nums">{{ order.distributorId }}</span>
            </a-descriptions-item>
            <a-descriptions-item label="买方外部标识">
              <span class="tabular-nums">{{ order.buyerExternalId || '-' }}</span>
            </a-descriptions-item>
            <a-descriptions-item label="是否自购">
              <StatusBadge :tone="order.isSelfPurchase ? 'info' : 'neutral'">
                {{ order.isSelfPurchase ? '是' : '否' }}
              </StatusBadge>
            </a-descriptions-item>
            <a-descriptions-item label="订单状态">
              <StatusBadge :tone="orderStatusMeta(order.orderStatus).tone" :label="orderStatusMeta(order.orderStatus).label" />
            </a-descriptions-item>
            <a-descriptions-item label="结算挂起">
              <StatusBadge :tone="order.settlementHold ? 'warning' : 'success'">
                {{ order.settlementHold ? '挂起' : '正常' }}
              </StatusBadge>
            </a-descriptions-item>
            <a-descriptions-item label="订单创建时间">
              <span class="tabular-nums">{{ formatOrderDateTime(order.createdAt) }}</span>
            </a-descriptions-item>
          </a-descriptions>
        </section>

        <section class="detail-section">
          <h3 class="section-title">金额</h3>
          <div class="amount-grid">
            <div class="amount-item">
              <span class="amount-label">实付总额</span>
              <MoneyText :cents="order.totalPaidAmount" />
            </div>
            <div class="amount-item">
              <span class="amount-label">运费</span>
              <MoneyText :cents="order.freightAmount" :colorize="false" />
            </div>
            <div class="amount-item">
              <span class="amount-label">可分润金额</span>
              <MoneyText :cents="order.commissionableAmount" :colorize="false" />
            </div>
            <div class="amount-item">
              <span class="amount-label">已退金额</span>
              <MoneyText :cents="order.refundedAmount" />
            </div>
          </div>
        </section>

        <section class="detail-section">
          <h3 class="section-title">结算与时间节点</h3>
          <a-descriptions :column="2" size="small" bordered>
            <a-descriptions-item label="支付时间">
              <span class="tabular-nums">{{ formatOrderDateTime(order.paidAt) }}</span>
            </a-descriptions-item>
            <a-descriptions-item label="发货时间">
              <span class="tabular-nums">{{ formatOrderDateTime(order.shippedAt) }}</span>
            </a-descriptions-item>
            <a-descriptions-item label="确认收货时间">
              <span class="tabular-nums">{{ formatOrderDateTime(order.receivedAt) }}</span>
            </a-descriptions-item>
            <a-descriptions-item label="预计结算时间">
              <span class="tabular-nums">{{ formatOrderDateTime(order.expectedSettleAt) }}</span>
            </a-descriptions-item>
            <a-descriptions-item label="实际结算时间">
              <span class="tabular-nums">{{ formatOrderDateTime(order.settledAt) }}</span>
            </a-descriptions-item>
            <a-descriptions-item label="关闭时间">
              <span class="tabular-nums">{{ formatOrderDateTime(order.closedAt) }}</span>
            </a-descriptions-item>
          </a-descriptions>
        </section>

        <section class="detail-section">
          <h3 class="section-title">订单行明细（{{ items.length }}）</h3>
          <a-table
            v-if="items.length > 0"
            class="apple-table"
            :columns="itemColumns"
            :data-source="items"
            :pagination="false"
            :scroll="{ x: 1100 }"
            row-key="orderItemId"
            size="small"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'quantity'">
                <span class="tabular-nums">{{ record.quantity ?? 0 }}</span>
              </template>
              <template v-else-if="column.key === 'refundedQuantity'">
                <span class="tabular-nums">{{ record.refundedQuantity ?? 0 }}</span>
              </template>
              <template v-else-if="column.key === 'paidAmount'">
                <MoneyText :cents="record.paidAmount" :colorize="false" />
              </template>
              <template v-else-if="column.key === 'commissionableAmount'">
                <MoneyText :cents="record.commissionableAmount" :colorize="false" />
              </template>
              <template v-else-if="column.key === 'refundedAmount'">
                <MoneyText :cents="record.refundedAmount" />
              </template>
              <template v-else-if="column.key === 'createdAt'">
                <span class="tabular-nums">{{ formatOrderDateTime(record.createdAt) }}</span>
              </template>
              <template v-else>
                {{ record[column.dataIndex] ?? '-' }}
              </template>
            </template>
          </a-table>
          <a-empty v-else description="该订单暂无订单行明细" />
        </section>

        <section class="detail-section">
          <h3 class="section-title">归因快照</h3>
          <template v-if="attribution">
            <a-descriptions :column="2" size="small" bordered>
              <a-descriptions-item label="快照ID">
                <span class="tabular-nums">{{ attribution.snapshotId }}</span>
              </a-descriptions-item>
              <a-descriptions-item label="直接归因分销商ID">
                <span class="tabular-nums">{{ attribution.directDistributorId }}</span>
              </a-descriptions-item>
              <a-descriptions-item label="自购开关（下单时）">
                <StatusBadge :tone="attribution.selfPurchaseEnabled ? 'info' : 'neutral'">
                  {{ attribution.selfPurchaseEnabled ? '开启' : '关闭' }}
                </StatusBadge>
              </a-descriptions-item>
              <a-descriptions-item label="规则版本">
                {{ attribution.ruleVersion || '-' }}
              </a-descriptions-item>
              <a-descriptions-item label="快照时间" :span="2">
                <span class="tabular-nums">{{ formatOrderDateTime(attribution.createdAt) }}</span>
              </a-descriptions-item>
            </a-descriptions>

            <div class="chain-block">
              <h4 class="chain-title">归因链路（下单时）</h4>
              <a-table
                v-if="chain.length > 0"
                class="apple-table"
                :columns="chainColumns"
                :data-source="chain"
                :pagination="false"
                row-key="distributorId"
                size="small"
              >
                <template #bodyCell="{ column, record }">
                  <template v-if="column.key === 'status'">
                    {{ distributorStatusLabel(record.status) }}
                  </template>
                  <template v-else-if="column.key === 'tierId'">
                    <span class="tabular-nums">{{ record.tierId ?? '-' }}</span>
                  </template>
                  <template v-else>
                    <span class="tabular-nums">{{ record[column.dataIndex] ?? '-' }}</span>
                  </template>
                </template>
              </a-table>
              <a-empty v-else description="归因快照链路为空" />
            </div>
          </template>
          <a-empty v-else description="该订单暂无归因快照" />
        </section>

        <section v-if="reverseOrders.length > 0" class="detail-section">
          <h3 class="section-title">关联逆向订单（{{ reverseOrders.length }}）</h3>
          <a-table
            class="apple-table"
            :columns="reverseColumns"
            :data-source="reverseOrders"
            :pagination="false"
            :scroll="{ x: 760 }"
            row-key="reverseOrderId"
            size="small"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'reverseType'">
                {{ reverseTypeLabel(record.reverseType) }}
              </template>
              <template v-else-if="column.key === 'status'">
                <StatusBadge
                  :tone="reverseStatusMeta(record.status).tone"
                  :label="reverseStatusMeta(record.status).label"
                />
              </template>
              <template v-else-if="column.key === 'refundAmount'">
                <MoneyText :cents="record.refundAmount" :colorize="false" />
              </template>
              <template v-else-if="column.key === 'refundedAt'">
                <span class="tabular-nums">{{ formatOrderDateTime(record.refundedAt) }}</span>
              </template>
              <template v-else>
                {{ record[column.dataIndex] ?? '-' }}
              </template>
            </template>
          </a-table>
        </section>
      </div>

      <a-empty v-else-if="!loading" description="暂无订单详情" />
    </a-spin>
  </a-drawer>
</template>

<style scoped>
.detail-body {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.detail-section {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.section-title {
  margin: 0;
  color: var(--apple-text);
  font-size: 15px;
  font-weight: 600;
  line-height: 22px;
}

.amount-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}

.amount-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 12px;
  border: 1px solid var(--apple-border);
  border-radius: 10px;
  background: var(--apple-bg-container);
}

.amount-label {
  color: var(--apple-text-secondary);
  font-size: 12px;
  line-height: 18px;
}

.amount-item :deep(.money-text) {
  font-size: 16px;
  font-weight: 600;
}

.chain-block {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.chain-title {
  margin: 0;
  color: var(--apple-text-secondary);
  font-size: 13px;
  font-weight: 500;
}

.detail-error {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.detail-error-actions {
  display: flex;
  justify-content: flex-end;
}
</style>
