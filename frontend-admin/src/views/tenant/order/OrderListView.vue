<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { message } from 'ant-design-vue'
import { ApiError, type ExportQueryParams } from '@/api/http'
import {
  listTenantOrders,
  ORDER_SORT_BY_OPTIONS,
  ORDER_STATUS_OPTIONS,
  ORDER_TIME_FIELD_OPTIONS,
  type OrderStatus,
  type OrderSummary,
  type TenantOrderQuery,
} from '@/api/order'
import DocumentFilterBar, { type DocumentFilterQuery } from '@/components/DocumentFilterBar.vue'
import ExportCsvButton from '@/components/ExportCsvButton.vue'
import MoneyText from '@/components/MoneyText.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { buildDocumentFilterQuery } from '@/utils/documentExport'
import OrderDetailDrawer from './components/OrderDetailDrawer.vue'

type StatusBadgeTone = 'success' | 'warning' | 'error' | 'info' | 'neutral'

const ORDER_STATUS_META: Record<OrderStatus, { label: string; tone: StatusBadgeTone }> = {
  PAID: { label: '已支付', tone: 'info' },
  SHIPPED: { label: '已发货', tone: 'info' },
  RECEIVED: { label: '已收货', tone: 'warning' },
  SETTLED: { label: '已结算', tone: 'success' },
  CLOSED: { label: '已关闭', tone: 'neutral' },
}

function orderStatusMeta(status?: string | null) {
  return (
    ORDER_STATUS_META[(status ?? '') as OrderStatus] ?? {
      label: status ?? '-',
      tone: 'neutral' as StatusBadgeTone,
    }
  )
}

function formatDateTime(value?: string | null) {
  if (!value) return '-'
  return value.replace('T', ' ').replace(/\.\d+.*$/, '')
}

function createDefaultQuery(): TenantOrderQuery {
  return {
    timeField: 'createdAt',
    from: undefined,
    to: undefined,
    sortBy: 'createdAt',
    sortDir: 'DESC',
  }
}

const SETTLEMENT_HOLD_OPTIONS = [
  { label: '挂起', value: true },
  { label: '正常', value: false },
]

const route = useRoute()

// 工作台卡片可携带 ?orderStatus=RECEIVED 直达筛选态
const initialOrderStatus =
  typeof route.query.orderStatus === 'string' && Object.prototype.hasOwnProperty.call(ORDER_STATUS_META, route.query.orderStatus)
    ? (route.query.orderStatus as OrderStatus)
    : undefined

const businessFilters = reactive({
  orderNo: '',
  externalOrderNo: '',
  distributorId: undefined as number | undefined,
  orderStatus: initialOrderStatus,
  settlementHold: undefined as boolean | undefined,
})

const filterResetKey = ref(0)
const appliedQuery = ref<TenantOrderQuery>({ ...createDefaultQuery(), orderStatus: initialOrderStatus })
// 筛选栏当前草稿（未点「查询」前也实时同步），供导出使用
const draftFilter = ref<DocumentFilterQuery>({
  timeField: 'createdAt',
  from: undefined,
  to: undefined,
  sortBy: 'createdAt',
  sortDir: 'DESC',
})
const loading = ref(false)
const items = ref<OrderSummary[]>([])
const total = ref(0)
const pageNo = ref(1)
const pageSize = ref(20)
let requestSeq = 0

const detailOpen = ref(false)
const detailOrderId = ref<number | null>(null)

const columns = [
  { title: '系统订单号', dataIndex: 'orderNo', key: 'orderNo', width: 180, fixed: 'left' as const },
  { title: '外部订单号', dataIndex: 'externalOrderNo', key: 'externalOrderNo', width: 170 },
  { title: '渠道编码', dataIndex: 'channelCode', key: 'channelCode', width: 110 },
  { title: '分销商ID', dataIndex: 'distributorId', key: 'distributorId', width: 110, align: 'right' as const },
  { title: '是否自购', dataIndex: 'isSelfPurchase', key: 'isSelfPurchase', width: 90 },
  { title: '实付总额', dataIndex: 'totalPaidAmount', key: 'totalPaidAmount', width: 120, align: 'right' as const },
  { title: '运费', dataIndex: 'freightAmount', key: 'freightAmount', width: 100, align: 'right' as const },
  { title: '可分润金额', dataIndex: 'commissionableAmount', key: 'commissionableAmount', width: 120, align: 'right' as const },
  { title: '已退金额', dataIndex: 'refundedAmount', key: 'refundedAmount', width: 110, align: 'right' as const },
  { title: '订单状态', dataIndex: 'orderStatus', key: 'orderStatus', width: 100 },
  { title: '结算挂起', dataIndex: 'settlementHold', key: 'settlementHold', width: 100 },
  { title: '支付时间', dataIndex: 'paidAt', key: 'paidAt', width: 170 },
  { title: '发货时间', dataIndex: 'shippedAt', key: 'shippedAt', width: 170 },
  { title: '确认收货时间', dataIndex: 'receivedAt', key: 'receivedAt', width: 170 },
  { title: '预计结算时间', dataIndex: 'expectedSettleAt', key: 'expectedSettleAt', width: 170 },
  { title: '实际结算时间', dataIndex: 'settledAt', key: 'settledAt', width: 170 },
  { title: '关闭时间', dataIndex: 'closedAt', key: 'closedAt', width: 170 },
  { title: '创建时间', dataIndex: 'createdAt', key: 'createdAt', width: 170 },
  { title: '操作', key: 'action', width: 100, fixed: 'right' as const },
]

const hasActiveFilters = computed(() => {
  const q = appliedQuery.value
  return Boolean(
    q.orderNo ||
      q.externalOrderNo ||
      q.distributorId !== undefined ||
      q.orderStatus ||
      (q.settlementHold !== undefined && q.settlementHold !== null) ||
      q.from ||
      q.to,
  )
})

const exportParams = computed<ExportQueryParams>(() => {
  const q = buildAppliedQuery(draftFilter.value)
  return {
    timeField: q.timeField,
    from: q.from,
    to: q.to,
    sortBy: q.sortBy,
    sortDir: q.sortDir,
    orderNo: q.orderNo,
    externalOrderNo: q.externalOrderNo,
    distributorId: q.distributorId,
    orderStatus: q.orderStatus,
    settlementHold: q.settlementHold,
  }
})

const pagination = computed(() => ({
  current: pageNo.value,
  pageSize: pageSize.value,
  total: total.value,
  showSizeChanger: true,
  pageSizeOptions: ['10', '20', '50', '100'],
  showTotal: (count: number) => `共 ${count} 条`,
}))

async function loadOrders() {
  const seq = ++requestSeq
  loading.value = true
  try {
    const result = await listTenantOrders({
      ...appliedQuery.value,
      pageNo: pageNo.value,
      pageSize: pageSize.value,
    })
    if (seq !== requestSeq) return
    items.value = result.items ?? []
    total.value = result.total ?? 0
  } catch (error) {
    if (seq !== requestSeq) return
    items.value = []
    total.value = 0
    message.error(error instanceof ApiError ? error.message : '分销订单加载失败，请稍后重试')
  } finally {
    if (seq === requestSeq) {
      loading.value = false
    }
  }
}

function buildAppliedQuery(doc: DocumentFilterQuery): TenantOrderQuery {
  const orderNo = businessFilters.orderNo.trim()
  const externalOrderNo = businessFilters.externalOrderNo.trim()
  return {
    ...buildDocumentFilterQuery(doc),
    orderNo: orderNo || undefined,
    externalOrderNo: externalOrderNo || undefined,
    distributorId:
      typeof businessFilters.distributorId === 'number' && Number.isFinite(businessFilters.distributorId)
        ? businessFilters.distributorId
        : undefined,
    orderStatus: businessFilters.orderStatus || undefined,
    settlementHold: businessFilters.settlementHold,
  }
}

function handleSearch(doc: DocumentFilterQuery) {
  appliedQuery.value = buildAppliedQuery(doc)
  pageNo.value = 1
  void loadOrders()
}

function handleDraftChange(doc: DocumentFilterQuery) {
  draftFilter.value = doc
}

function handleReset(doc: DocumentFilterQuery) {
  businessFilters.orderNo = ''
  businessFilters.externalOrderNo = ''
  businessFilters.distributorId = undefined
  businessFilters.orderStatus = undefined
  businessFilters.settlementHold = undefined
  appliedQuery.value = {
    ...createDefaultQuery(),
    timeField: doc.timeField,
    from: doc.from,
    to: doc.to,
    sortBy: doc.sortBy,
    sortDir: doc.sortDir,
  }
  pageNo.value = 1
  void loadOrders()
}

function handleResetAll() {
  filterResetKey.value += 1
  businessFilters.orderNo = ''
  businessFilters.externalOrderNo = ''
  businessFilters.distributorId = undefined
  businessFilters.orderStatus = undefined
  businessFilters.settlementHold = undefined
  appliedQuery.value = createDefaultQuery()
  pageNo.value = 1
  void loadOrders()
}

function handleTableChange(paginationConfig: { current?: number; pageSize?: number }) {
  const nextPageSize = paginationConfig.pageSize ?? pageSize.value
  if (nextPageSize !== pageSize.value) {
    pageNo.value = 1
    pageSize.value = nextPageSize
  } else {
    pageNo.value = paginationConfig.current ?? 1
  }
  void loadOrders()
}

function openDetail(orderId: number) {
  detailOrderId.value = orderId
  detailOpen.value = true
}

onMounted(() => {
  void loadOrders()
})
</script>

<template>
  <div class="order-list-page">
    <PageHeader title="分销订单" subtitle="查看分销订单主信息、金额、结算时间节点与归因快照，支持受控 CSV 导出">
      <template #extra>
        <ExportCsvButton url="/orders/export" :params="exportParams" channel="tenant" />
      </template>
    </PageHeader>

    <DocumentFilterBar
      :key="filterResetKey"
      :time-field-options="ORDER_TIME_FIELD_OPTIONS"
      :sort-by-options="ORDER_SORT_BY_OPTIONS"
      default-time-field="createdAt"
      default-sort-by="createdAt"
      default-sort-dir="DESC"
      :loading="loading"
      @search="handleSearch"
      @reset="handleReset"
      @draft-change="handleDraftChange"
    >
      <div class="filter-item">
        <span class="filter-label">系统订单号</span>
        <a-input v-model:value="businessFilters.orderNo" allow-clear placeholder="模糊查询" class="filter-input" />
      </div>
      <div class="filter-item">
        <span class="filter-label">外部订单号</span>
        <a-input
          v-model:value="businessFilters.externalOrderNo"
          allow-clear
          placeholder="模糊查询"
          class="filter-input"
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">分销商ID</span>
        <a-input-number
          v-model:value="businessFilters.distributorId"
          :min="1"
          :precision="0"
          :controls="false"
          placeholder="精确匹配"
          class="filter-number"
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">订单状态</span>
        <a-select
          v-model:value="businessFilters.orderStatus"
          :options="ORDER_STATUS_OPTIONS"
          allow-clear
          placeholder="全部"
          class="filter-select-wide"
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">结算挂起</span>
        <a-select
          v-model:value="businessFilters.settlementHold"
          :options="SETTLEMENT_HOLD_OPTIONS"
          allow-clear
          placeholder="全部"
          class="filter-select"
        />
      </div>
    </DocumentFilterBar>

    <div class="apple-card table-card">
      <div v-if="!loading && items.length === 0" class="empty-state">
        <a-empty :description="hasActiveFilters ? '当前筛选条件下无匹配记录' : '暂无数据'">
          <template #description>
            <div class="empty-description">
              <span class="empty-title">{{ hasActiveFilters ? '当前筛选条件下无匹配记录' : '暂无数据' }}</span>
              <span class="empty-hint">
                {{ hasActiveFilters ? '可调整筛选条件或重置后重试' : '尚未产生分销订单' }}
              </span>
            </div>
          </template>
          <a-button v-if="hasActiveFilters" @click="handleResetAll">重置筛选</a-button>
        </a-empty>
      </div>

      <a-table
        v-else
        class="apple-table"
        :columns="columns"
        :data-source="items"
        :loading="loading"
        :pagination="pagination"
        :scroll="{ x: 2300 }"
        row-key="orderId"
        size="small"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'orderNo'">
            <a-button type="link" size="small" class="order-no-link" @click="openDetail(record.orderId)">
              {{ record.orderNo }}
            </a-button>
          </template>
          <template v-else-if="column.key === 'distributorId'">
            <span class="tabular-nums">{{ record.distributorId }}</span>
          </template>
          <template v-else-if="column.key === 'isSelfPurchase'">
            <StatusBadge :tone="record.isSelfPurchase ? 'info' : 'neutral'">
              {{ record.isSelfPurchase ? '是' : '否' }}
            </StatusBadge>
          </template>
          <template v-else-if="column.key === 'totalPaidAmount'">
            <MoneyText :cents="record.totalPaidAmount" />
          </template>
          <template v-else-if="column.key === 'freightAmount'">
            <MoneyText :cents="record.freightAmount" :colorize="false" />
          </template>
          <template v-else-if="column.key === 'commissionableAmount'">
            <MoneyText :cents="record.commissionableAmount" :colorize="false" />
          </template>
          <template v-else-if="column.key === 'refundedAmount'">
            <MoneyText :cents="record.refundedAmount" />
          </template>
          <template v-else-if="column.key === 'orderStatus'">
            <StatusBadge
              :tone="orderStatusMeta(record.orderStatus).tone"
              :label="orderStatusMeta(record.orderStatus).label"
            />
          </template>
          <template v-else-if="column.key === 'settlementHold'">
            <StatusBadge :tone="record.settlementHold ? 'warning' : 'success'">
              {{ record.settlementHold ? '挂起' : '正常' }}
            </StatusBadge>
          </template>
          <template v-else-if="column.key === 'paidAt'">
            <span class="tabular-nums">{{ formatDateTime(record.paidAt) }}</span>
          </template>
          <template v-else-if="column.key === 'shippedAt'">
            <span class="tabular-nums">{{ formatDateTime(record.shippedAt) }}</span>
          </template>
          <template v-else-if="column.key === 'receivedAt'">
            <span class="tabular-nums">{{ formatDateTime(record.receivedAt) }}</span>
          </template>
          <template v-else-if="column.key === 'expectedSettleAt'">
            <span class="tabular-nums">{{ formatDateTime(record.expectedSettleAt) }}</span>
          </template>
          <template v-else-if="column.key === 'settledAt'">
            <span class="tabular-nums">{{ formatDateTime(record.settledAt) }}</span>
          </template>
          <template v-else-if="column.key === 'closedAt'">
            <span class="tabular-nums">{{ formatDateTime(record.closedAt) }}</span>
          </template>
          <template v-else-if="column.key === 'createdAt'">
            <span class="tabular-nums">{{ formatDateTime(record.createdAt) }}</span>
          </template>
          <template v-else-if="column.key === 'action'">
            <a-button type="link" size="small" @click="openDetail(record.orderId)">查看详情</a-button>
          </template>
          <template v-else>
            <span :class="column.key === 'externalOrderNo' || column.key === 'channelCode' ? 'tabular-nums' : ''">
              {{ record[column.dataIndex] || '-' }}
            </span>
          </template>
        </template>
      </a-table>
    </div>

    <OrderDetailDrawer v-model:open="detailOpen" :order-id="detailOrderId" />
  </div>
</template>

<style scoped>
.order-list-page {
  display: flex;
  flex-direction: column;
}

.filter-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.filter-label {
  color: #6e6e73;
  font-size: 12px;
  font-weight: 500;
  line-height: 18px;
}

.filter-input {
  width: 160px;
}

.filter-number {
  width: 120px;
}

.filter-select-wide {
  width: 132px;
}

.filter-select {
  width: 110px;
}

.table-card {
  padding: 12px 16px 16px;
}

.order-no-link {
  padding: 0;
  font-variant-numeric: tabular-nums;
}

.empty-state {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 56px 16px;
}

.empty-description {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.empty-title {
  color: #1d1d1f;
  font-size: 14px;
  font-weight: 500;
}

.empty-hint {
  color: #86868b;
  font-size: 12px;
}
</style>
