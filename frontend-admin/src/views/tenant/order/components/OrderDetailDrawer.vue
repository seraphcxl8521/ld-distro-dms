<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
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
    ElMessage.error(errorMessage.value)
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
  <el-drawer
    :model-value="props.open"
    title="分销订单详情"
    :size="780"
    direction="rtl"
    @close="handleClose"
  >
    <div v-loading="loading" class="detail-loading">
      <div v-if="errorMessage && !detail" class="detail-error">
        <el-alert type="error" show-icon :closable="false" :title="errorMessage" />
        <div class="detail-error-actions">
          <el-button type="primary" @click="handleRetry">重新加载</el-button>
        </div>
      </div>

      <div v-else-if="order" class="detail-body">
        <section class="detail-section">
          <h3 class="section-title">订单主信息</h3>
          <el-descriptions :column="2" size="small" border>
            <el-descriptions-item label="订单ID">
              <span class="tabular-nums">{{ order.orderId }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="系统订单号">
              <span class="tabular-nums">{{ order.orderNo }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="外部订单号">
              <span class="tabular-nums">{{ order.externalOrderNo || '-' }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="渠道编码">
              <span class="tabular-nums">{{ order.channelCode || '-' }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="归因分销商ID">
              <span class="tabular-nums">{{ order.distributorId }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="买方外部标识">
              <span class="tabular-nums">{{ order.buyerExternalId || '-' }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="是否自购">
              <StatusBadge :tone="order.isSelfPurchase ? 'info' : 'neutral'">
                {{ order.isSelfPurchase ? '是' : '否' }}
              </StatusBadge>
            </el-descriptions-item>
            <el-descriptions-item label="订单状态">
              <StatusBadge :tone="orderStatusMeta(order.orderStatus).tone" :label="orderStatusMeta(order.orderStatus).label" />
            </el-descriptions-item>
            <el-descriptions-item label="结算挂起">
              <StatusBadge :tone="order.settlementHold ? 'warning' : 'success'">
                {{ order.settlementHold ? '挂起' : '正常' }}
              </StatusBadge>
            </el-descriptions-item>
            <el-descriptions-item label="订单创建时间">
              <span class="tabular-nums">{{ formatOrderDateTime(order.createdAt) }}</span>
            </el-descriptions-item>
          </el-descriptions>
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
          <el-descriptions :column="2" size="small" border>
            <el-descriptions-item label="支付时间">
              <span class="tabular-nums">{{ formatOrderDateTime(order.paidAt) }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="发货时间">
              <span class="tabular-nums">{{ formatOrderDateTime(order.shippedAt) }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="确认收货时间">
              <span class="tabular-nums">{{ formatOrderDateTime(order.receivedAt) }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="预计结算时间">
              <span class="tabular-nums">{{ formatOrderDateTime(order.expectedSettleAt) }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="实际结算时间">
              <span class="tabular-nums">{{ formatOrderDateTime(order.settledAt) }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="关闭时间">
              <span class="tabular-nums">{{ formatOrderDateTime(order.closedAt) }}</span>
            </el-descriptions-item>
          </el-descriptions>
        </section>

        <section class="detail-section">
          <h3 class="section-title">订单行明细（{{ items.length }}）</h3>
          <el-table
            v-if="items.length > 0"
            class="apple-table"
            :data="items"
            row-key="orderItemId"
            size="small"
            style="width: 100%"
          >
            <el-table-column prop="externalItemId" label="外部订单行ID" width="140" show-overflow-tooltip>
              <template #default="{ row }">{{ row.externalItemId ?? '-' }}</template>
            </el-table-column>
            <el-table-column prop="externalSkuId" label="外部SKU ID" width="130" show-overflow-tooltip>
              <template #default="{ row }">{{ row.externalSkuId ?? '-' }}</template>
            </el-table-column>
            <el-table-column prop="skuName" label="SKU名称" width="180" show-overflow-tooltip>
              <template #default="{ row }">{{ row.skuName ?? '-' }}</template>
            </el-table-column>
            <el-table-column prop="quantity" label="数量" width="70" align="right">
              <template #default="{ row }">
                <span class="tabular-nums">{{ row.quantity ?? 0 }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="paidAmount" label="行实付金额" width="120" align="right">
              <template #default="{ row }">
                <MoneyText :cents="row.paidAmount" :colorize="false" />
              </template>
            </el-table-column>
            <el-table-column prop="commissionableAmount" label="行分润基数" width="120" align="right">
              <template #default="{ row }">
                <MoneyText :cents="row.commissionableAmount" :colorize="false" />
              </template>
            </el-table-column>
            <el-table-column prop="refundedQuantity" label="已退数量" width="90" align="right">
              <template #default="{ row }">
                <span class="tabular-nums">{{ row.refundedQuantity ?? 0 }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="refundedAmount" label="已退金额" width="110" align="right">
              <template #default="{ row }">
                <MoneyText :cents="row.refundedAmount" />
              </template>
            </el-table-column>
            <el-table-column prop="createdAt" label="创建时间" width="160">
              <template #default="{ row }">
                <span class="tabular-nums">{{ formatOrderDateTime(row.createdAt) }}</span>
              </template>
            </el-table-column>
          </el-table>
          <el-empty v-else description="该订单暂无订单行明细" />
        </section>

        <section class="detail-section">
          <h3 class="section-title">归因快照</h3>
          <template v-if="attribution">
            <el-descriptions :column="2" size="small" border>
              <el-descriptions-item label="快照ID">
                <span class="tabular-nums">{{ attribution.snapshotId }}</span>
              </el-descriptions-item>
              <el-descriptions-item label="直接归因分销商ID">
                <span class="tabular-nums">{{ attribution.directDistributorId }}</span>
              </el-descriptions-item>
              <el-descriptions-item label="自购开关（下单时）">
                <StatusBadge :tone="attribution.selfPurchaseEnabled ? 'info' : 'neutral'">
                  {{ attribution.selfPurchaseEnabled ? '开启' : '关闭' }}
                </StatusBadge>
              </el-descriptions-item>
              <el-descriptions-item label="规则版本">
                {{ attribution.ruleVersion || '-' }}
              </el-descriptions-item>
              <el-descriptions-item label="快照时间" :span="2">
                <span class="tabular-nums">{{ formatOrderDateTime(attribution.createdAt) }}</span>
              </el-descriptions-item>
            </el-descriptions>

            <div class="chain-block">
              <h4 class="chain-title">归因链路（下单时）</h4>
              <el-table
                v-if="chain.length > 0"
                class="apple-table"
                :data="chain"
                row-key="distributorId"
                size="small"
                style="width: 100%"
              >
                <el-table-column prop="distributorId" label="分销商ID" width="110">
                  <template #default="{ row }">
                    <span class="tabular-nums">{{ row.distributorId ?? '-' }}</span>
                  </template>
                </el-table-column>
                <el-table-column prop="level" label="链路层级" width="100">
                  <template #default="{ row }">
                    <span class="tabular-nums">{{ row.level ?? '-' }}</span>
                  </template>
                </el-table-column>
                <el-table-column prop="tierId" label="等级ID" width="100">
                  <template #default="{ row }">
                    <span class="tabular-nums">{{ row.tierId ?? '-' }}</span>
                  </template>
                </el-table-column>
                <el-table-column prop="tierLevel" label="等级层级" width="100">
                  <template #default="{ row }">
                    <span class="tabular-nums">{{ row.tierLevel ?? '-' }}</span>
                  </template>
                </el-table-column>
                <el-table-column prop="status" label="快照状态" width="100">
                  <template #default="{ row }">
                    {{ distributorStatusLabel(row.status) }}
                  </template>
                </el-table-column>
              </el-table>
              <el-empty v-else description="归因快照链路为空" />
            </div>
          </template>
          <el-empty v-else description="该订单暂无归因快照" />
        </section>

        <section v-if="reverseOrders.length > 0" class="detail-section">
          <h3 class="section-title">关联逆向订单（{{ reverseOrders.length }}）</h3>
          <el-table
            class="apple-table"
            :data="reverseOrders"
            row-key="reverseOrderId"
            size="small"
            style="width: 100%"
          >
            <el-table-column prop="reverseNo" label="逆向单号" width="160" show-overflow-tooltip>
              <template #default="{ row }">{{ row.reverseNo ?? '-' }}</template>
            </el-table-column>
            <el-table-column prop="externalReverseNo" label="外部售后单号" width="150" show-overflow-tooltip>
              <template #default="{ row }">{{ row.externalReverseNo ?? '-' }}</template>
            </el-table-column>
            <el-table-column prop="reverseType" label="类型" width="100">
              <template #default="{ row }">
                {{ reverseTypeLabel(row.reverseType) }}
              </template>
            </el-table-column>
            <el-table-column prop="status" label="状态" width="90">
              <template #default="{ row }">
                <StatusBadge
                  :tone="reverseStatusMeta(row.status).tone"
                  :label="reverseStatusMeta(row.status).label"
                />
              </template>
            </el-table-column>
            <el-table-column prop="refundAmount" label="退款金额" width="110" align="right">
              <template #default="{ row }">
                <MoneyText :cents="row.refundAmount" :colorize="false" />
              </template>
            </el-table-column>
            <el-table-column prop="refundedAt" label="退款完成时间" width="160">
              <template #default="{ row }">
                <span class="tabular-nums">{{ formatOrderDateTime(row.refundedAt) }}</span>
              </template>
            </el-table-column>
          </el-table>
        </section>
      </div>

      <el-empty v-else-if="!loading" description="暂无订单详情" />
    </div>
  </el-drawer>
</template>

<style scoped>
:deep(.el-drawer__body) {
  padding: 16px 20px;
}

.detail-loading {
  min-height: 120px;
}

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
