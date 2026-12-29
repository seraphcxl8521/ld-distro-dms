<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { message, type TableColumnsType, type TablePaginationConfig } from 'ant-design-vue'
import DocumentFilterBar from '@/components/DocumentFilterBar.vue'
import ExportCsvButton from '@/components/ExportCsvButton.vue'
import MoneyText from '@/components/MoneyText.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge, { type StatusBadgeTone } from '@/components/StatusBadge.vue'
import {
  ORDER_ITEM_ENDPOINTS,
  fetchOrderItems,
  type OrderItemQuery,
  type OrderItemRowView,
  type OrderStatus,
} from '@/api/orderSub'
import type { SortDir } from '@/api/types'

interface DocumentFilterQuery {
  timeField: string
  from: string | undefined
  to: string | undefined
  sortBy: string
  sortDir: SortDir
}

const timeFieldOptions = [
  { label: '创建时间', value: 'createdAt' },
  { label: '支付时间', value: 'paidAt' },
  { label: '发货时间', value: 'shippedAt' },
  { label: '确认收货时间', value: 'receivedAt' },
  { label: '预计结算时间', value: 'expectedSettleAt' },
  { label: '实际结算时间', value: 'settledAt' },
  { label: '关闭时间', value: 'closedAt' },
]

const sortByOptions = [
  ...timeFieldOptions,
  { label: '行实付金额', value: 'paidAmount' },
  { label: '行分润基数', value: 'commissionableAmount' },
]

const orderStatusOptions = [
  { label: '已支付', value: 'PAID' },
  { label: '已发货', value: 'SHIPPED' },
  { label: '已收货', value: 'RECEIVED' },
  { label: '已结算', value: 'SETTLED' },
  { label: '已关闭', value: 'CLOSED' },
]

const settlementHoldOptions = [
  { label: '是', value: true },
  { label: '否', value: false },
]

const columns: TableColumnsType = [
  { title: '订单行ID', dataIndex: 'itemId', key: 'itemId', width: 100 },
  { title: '系统订单号', dataIndex: 'orderNo', key: 'orderNo', width: 180 },
  { title: '外部订单号', dataIndex: 'externalOrderNo', key: 'externalOrderNo', width: 180 },
  { title: '渠道编码', dataIndex: 'channelCode', key: 'channelCode', width: 110 },
  { title: '归因分销商ID', dataIndex: 'distributorId', key: 'distributorId', width: 120 },
  { title: '订单状态', dataIndex: 'orderStatus', key: 'orderStatus', width: 100 },
  { title: '外部订单行ID', dataIndex: 'externalItemId', key: 'externalItemId', width: 150 },
  { title: '外部SKU ID', dataIndex: 'externalSkuId', key: 'externalSkuId', width: 150 },
  { title: '外部类目ID', dataIndex: 'externalCategoryId', key: 'externalCategoryId', width: 130 },
  { title: 'SKU名称', dataIndex: 'skuName', key: 'skuName', width: 200, ellipsis: true },
  { title: '购买数量', dataIndex: 'quantity', key: 'quantity', width: 90 },
  { title: '行实付金额（元）', dataIndex: 'paidAmount', key: 'paidAmount', width: 140, align: 'right' },
  { title: '行分润基数（元）', dataIndex: 'commissionableAmount', key: 'commissionableAmount', width: 140, align: 'right' },
  { title: '已退数量', dataIndex: 'refundedQuantity', key: 'refundedQuantity', width: 90 },
  { title: '已退金额（元）', dataIndex: 'refundedAmount', key: 'refundedAmount', width: 130, align: 'right' },
  { title: '支付时间', dataIndex: 'paidAt', key: 'paidAt', width: 170 },
  { title: '发货时间', dataIndex: 'shippedAt', key: 'shippedAt', width: 170 },
  { title: '确认收货时间', dataIndex: 'receivedAt', key: 'receivedAt', width: 170 },
  { title: '实际结算时间', dataIndex: 'settledAt', key: 'settledAt', width: 170 },
  { title: '关闭时间', dataIndex: 'closedAt', key: 'closedAt', width: 170 },
  { title: '订单创建时间', dataIndex: 'orderCreatedAt', key: 'orderCreatedAt', width: 170 },
]

const filters = reactive({
  orderNo: '',
  externalOrderNo: '',
  distributorId: null as number | null,
  orderStatus: undefined as OrderStatus | undefined,
  settlementHold: undefined as boolean | undefined,
  externalSkuId: '',
  externalCategoryId: '',
})

function resetFilters() {
  filters.orderNo = ''
  filters.externalOrderNo = ''
  filters.distributorId = null
  filters.orderStatus = undefined
  filters.settlementHold = undefined
  filters.externalSkuId = ''
  filters.externalCategoryId = ''
}

function trimOrUndefined(value: string): string | undefined {
  const trimmed = value.trim()
  return trimmed ? trimmed : undefined
}

function buildQuery(doc: DocumentFilterQuery, pageNo: number, pageSize: number): OrderItemQuery {
  return {
    orderNo: trimOrUndefined(filters.orderNo),
    externalOrderNo: trimOrUndefined(filters.externalOrderNo),
    distributorId: filters.distributorId ?? undefined,
    orderStatus: filters.orderStatus,
    settlementHold: filters.settlementHold,
    externalSkuId: trimOrUndefined(filters.externalSkuId),
    externalCategoryId: trimOrUndefined(filters.externalCategoryId),
    timeField: doc.timeField,
    from: doc.from,
    to: doc.to,
    sortBy: doc.sortBy,
    sortDir: doc.sortDir,
    pageNo,
    pageSize,
  }
}

const defaultQuery: DocumentFilterQuery = {
  timeField: 'createdAt',
  from: undefined,
  to: undefined,
  sortBy: 'createdAt',
  sortDir: 'DESC',
}

const appliedQuery = ref<OrderItemQuery>(buildQuery(defaultQuery, 1, 20))
const rows = ref<OrderItemRowView[]>([])
const total = ref(0)
const pageNo = ref(1)
const pageSize = ref(20)
const loading = ref(false)
const filterResetKey = ref(0)

const hasActiveFilters = computed(() => {
  const q = appliedQuery.value
  return Boolean(
    q.orderNo ||
      q.externalOrderNo ||
      q.distributorId !== undefined ||
      q.orderStatus ||
      (q.settlementHold !== undefined && q.settlementHold !== null) ||
      q.externalSkuId ||
      q.externalCategoryId ||
      q.from ||
      q.to,
  )
})

const pagination = computed<TablePaginationConfig>(() => ({
  current: pageNo.value,
  pageSize: pageSize.value,
  total: total.value,
  showSizeChanger: true,
  pageSizeOptions: ['10', '20', '50', '100'],
  showQuickJumper: true,
  showTotal: (count: number) => `共 ${count} 条`,
}))

const exportParams = computed(() => {
  const {
    orderNo,
    externalOrderNo,
    distributorId,
    orderStatus,
    settlementHold,
    externalSkuId,
    externalCategoryId,
    timeField,
    from,
    to,
    sortBy,
    sortDir,
  } = appliedQuery.value
  return {
    orderNo,
    externalOrderNo,
    distributorId,
    orderStatus,
    settlementHold,
    externalSkuId,
    externalCategoryId,
    timeField,
    from,
    to,
    sortBy,
    sortDir,
  }
})

async function load() {
  loading.value = true
  try {
    const result = await fetchOrderItems(appliedQuery.value)
    rows.value = result.items ?? []
    total.value = result.total ?? 0
  } catch (error) {
    message.error(error instanceof Error && error.message ? error.message : '订单行明细加载失败')
  } finally {
    loading.value = false
  }
}

function handleSearch(doc: DocumentFilterQuery) {
  pageNo.value = 1
  appliedQuery.value = buildQuery(doc, 1, pageSize.value)
  void load()
}

function handleReset(doc: DocumentFilterQuery) {
  resetFilters()
  pageNo.value = 1
  appliedQuery.value = buildQuery(doc, 1, pageSize.value)
  void load()
}

function handleResetAll() {
  filterResetKey.value += 1
  resetFilters()
  pageNo.value = 1
  appliedQuery.value = buildQuery(defaultQuery, 1, pageSize.value)
  void load()
}

function handleTableChange(next: TablePaginationConfig) {
  const nextSize = next.pageSize ?? pageSize.value
  const nextPage = nextSize !== pageSize.value ? 1 : (next.current ?? 1)
  pageNo.value = nextPage
  pageSize.value = nextSize
  appliedQuery.value = { ...appliedQuery.value, pageNo: nextPage, pageSize: nextSize }
  void load()
}

function orderStatusLabel(status: OrderStatus): string {
  switch (status) {
    case 'PAID':
      return '已支付'
    case 'SHIPPED':
      return '已发货'
    case 'RECEIVED':
      return '已收货'
    case 'SETTLED':
      return '已结算'
    case 'CLOSED':
      return '已关闭'
    default:
      return status
  }
}

function orderStatusTone(status: OrderStatus): StatusBadgeTone {
  switch (status) {
    case 'SETTLED':
      return 'success'
    case 'CLOSED':
      return 'neutral'
    case 'PAID':
      return 'warning'
    default:
      return 'info'
  }
}

function formatDateTime(value: string | null | undefined): string {
  return value ? value.replace('T', ' ') : '-'
}

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="order-item-list-view">
    <PageHeader title="订单行明细" subtitle="按订单行维度查询与受控导出，时间范围语义为左闭右开 [from, to)" />

    <DocumentFilterBar
      :key="filterResetKey"
      :time-field-options="timeFieldOptions"
      :sort-by-options="sortByOptions"
      :loading="loading"
      @search="handleSearch"
      @reset="handleReset"
    >
      <div class="filter-item">
        <span class="filter-label">系统订单号</span>
        <a-input v-model:value="filters.orderNo" class="filter-control" placeholder="系统订单号" allow-clear />
      </div>
      <div class="filter-item">
        <span class="filter-label">外部订单号</span>
        <a-input v-model:value="filters.externalOrderNo" class="filter-control" placeholder="外部订单号" allow-clear />
      </div>
      <div class="filter-item">
        <span class="filter-label">归因分销商ID</span>
        <a-input-number v-model:value="filters.distributorId" class="filter-control" :min="1" placeholder="分销商ID" />
      </div>
      <div class="filter-item">
        <span class="filter-label">订单状态</span>
        <a-select
          v-model:value="filters.orderStatus"
          class="filter-control"
          :options="orderStatusOptions"
          placeholder="全部状态"
          allow-clear
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">结算挂起</span>
        <a-select
          v-model:value="filters.settlementHold"
          class="filter-control"
          :options="settlementHoldOptions"
          placeholder="全部"
          allow-clear
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">外部SKU ID</span>
        <a-input v-model:value="filters.externalSkuId" class="filter-control" placeholder="外部SKU ID" allow-clear />
      </div>
      <div class="filter-item">
        <span class="filter-label">外部类目ID</span>
        <a-input v-model:value="filters.externalCategoryId" class="filter-control" placeholder="外部类目ID" allow-clear />
      </div>
    </DocumentFilterBar>

    <div class="apple-card table-card">
      <div class="table-toolbar">
        <span class="table-summary">共 {{ total }} 条订单行</span>
        <ExportCsvButton :url="ORDER_ITEM_ENDPOINTS.export" :params="exportParams" />
      </div>

      <div v-if="!loading && rows.length === 0" class="empty-state">
        <a-empty :description="hasActiveFilters ? '当前筛选条件下无匹配记录' : '暂无数据'">
          <template #description>
            <div class="empty-description">
              <span class="empty-title">{{ hasActiveFilters ? '当前筛选条件下无匹配记录' : '暂无数据' }}</span>
              <span class="empty-hint">
                {{ hasActiveFilters ? '可调整筛选条件或重置后重试' : '尚未产生订单行明细' }}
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
        :data-source="rows"
        :loading="loading"
        :pagination="pagination"
        :scroll="{ x: 2600 }"
        row-key="itemId"
        size="small"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'orderStatus'">
            <StatusBadge
              :tone="orderStatusTone(record.orderStatus)"
              :label="orderStatusLabel(record.orderStatus)"
            />
          </template>
          <template v-else-if="column.key === 'paidAmount'">
            <MoneyText :cents="record.paidAmount" />
          </template>
          <template v-else-if="column.key === 'commissionableAmount'">
            <MoneyText :cents="record.commissionableAmount" />
          </template>
          <template v-else-if="column.key === 'refundedAmount'">
            <MoneyText :cents="record.refundedAmount" />
          </template>
          <template v-else-if="column.key === 'paidAt'">{{ formatDateTime(record.paidAt) }}</template>
          <template v-else-if="column.key === 'shippedAt'">{{ formatDateTime(record.shippedAt) }}</template>
          <template v-else-if="column.key === 'receivedAt'">{{ formatDateTime(record.receivedAt) }}</template>
          <template v-else-if="column.key === 'settledAt'">{{ formatDateTime(record.settledAt) }}</template>
          <template v-else-if="column.key === 'closedAt'">{{ formatDateTime(record.closedAt) }}</template>
          <template v-else-if="column.key === 'orderCreatedAt'">{{ formatDateTime(record.orderCreatedAt) }}</template>
          <template v-else-if="column.key === 'externalOrderNo' || column.key === 'channelCode'">
            {{ record[column.key] ?? '-' }}
          </template>
        </template>
      </a-table>
    </div>
  </div>
</template>

<style scoped>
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

.filter-control {
  width: 148px;
}

.table-card {
  padding: 16px 20px;
}

.table-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.table-summary {
  color: #6e6e73;
  font-size: 13px;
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
