<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { message, type TableColumnsType, type TablePaginationConfig } from 'ant-design-vue'
import DocumentFilterBar from '@/components/DocumentFilterBar.vue'
import ExportCsvButton from '@/components/ExportCsvButton.vue'
import MoneyText from '@/components/MoneyText.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge, { type StatusBadgeTone } from '@/components/StatusBadge.vue'
import {
  REVERSE_ORDER_ENDPOINTS,
  fetchReverseOrders,
  type ReverseOrderQuery,
  type ReverseOrderStatus,
  type ReverseOrderSummaryView,
  type ReverseType,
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
  { label: '售后申请时间', value: 'appliedAt' },
  { label: '退款完成时间', value: 'refundedAt' },
  { label: '关闭时间', value: 'closedAt' },
]

const sortByOptions = [...timeFieldOptions, { label: '退款金额', value: 'refundAmount' }]

const statusOptions = [
  { label: '处理中', value: 'PROCESSING' },
  { label: '已退款', value: 'REFUNDED' },
  { label: '已关闭', value: 'CLOSED' },
]

const reverseTypeOptions = [
  { label: '仅退款', value: 'REFUND_ONLY' },
  { label: '退货退款', value: 'RETURN_REFUND' },
]

const columns: TableColumnsType = [
  { title: '逆向单ID', dataIndex: 'reverseOrderId', key: 'reverseOrderId', width: 110 },
  { title: '系统逆向单号', dataIndex: 'reverseNo', key: 'reverseNo', width: 190 },
  { title: '外部售后单号', dataIndex: 'externalReverseNo', key: 'externalReverseNo', width: 190 },
  { title: '关联订单ID', dataIndex: 'orderId', key: 'orderId', width: 120 },
  { title: '逆向类型', dataIndex: 'reverseType', key: 'reverseType', width: 120 },
  { title: '状态', dataIndex: 'status', key: 'status', width: 110 },
  { title: '退款金额（元）', dataIndex: 'refundAmount', key: 'refundAmount', width: 140, align: 'right' },
  { title: '是否含行明细', dataIndex: 'hasItemDetail', key: 'hasItemDetail', width: 120 },
  { title: '售后申请时间', dataIndex: 'appliedAt', key: 'appliedAt', width: 170 },
  { title: '退款完成时间', dataIndex: 'refundedAt', key: 'refundedAt', width: 170 },
  { title: '关闭时间', dataIndex: 'closedAt', key: 'closedAt', width: 170 },
  { title: '创建时间', dataIndex: 'createdAt', key: 'createdAt', width: 170 },
]

const filters = reactive({
  reverseNo: '',
  externalReverseNo: '',
  orderId: null as number | null,
  status: undefined as ReverseOrderStatus | undefined,
  reverseType: undefined as ReverseType | undefined,
})

function resetFilters() {
  filters.reverseNo = ''
  filters.externalReverseNo = ''
  filters.orderId = null
  filters.status = undefined
  filters.reverseType = undefined
}

function trimOrUndefined(value: string): string | undefined {
  const trimmed = value.trim()
  return trimmed ? trimmed : undefined
}

function buildQuery(doc: DocumentFilterQuery, pageNo: number, pageSize: number): ReverseOrderQuery {
  return {
    reverseNo: trimOrUndefined(filters.reverseNo),
    externalReverseNo: trimOrUndefined(filters.externalReverseNo),
    orderId: filters.orderId ?? undefined,
    status: filters.status,
    reverseType: filters.reverseType,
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

const appliedQuery = ref<ReverseOrderQuery>(buildQuery(defaultQuery, 1, 20))
// 筛选栏当前草稿（未点「查询」前也实时同步），供导出使用
const draftFilter = ref<DocumentFilterQuery>({ ...defaultQuery })
const rows = ref<ReverseOrderSummaryView[]>([])
const total = ref(0)
const pageNo = ref(1)
const pageSize = ref(20)
const loading = ref(false)
const filterResetKey = ref(0)

const hasActiveFilters = computed(() => {
  const q = appliedQuery.value
  return Boolean(
    q.reverseNo ||
      q.externalReverseNo ||
      q.orderId !== undefined ||
      q.status ||
      q.reverseType ||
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
  const { pageNo: _pageNo, pageSize: _pageSize, ...rest } = buildQuery(draftFilter.value, 1, pageSize.value)
  return rest
})

async function load() {
  loading.value = true
  try {
    const result = await fetchReverseOrders(appliedQuery.value)
    rows.value = result.items ?? []
    total.value = result.total ?? 0
  } catch (error) {
    message.error(error instanceof Error && error.message ? error.message : '逆向订单加载失败')
  } finally {
    loading.value = false
  }
}

function handleSearch(doc: DocumentFilterQuery) {
  pageNo.value = 1
  appliedQuery.value = buildQuery(doc, 1, pageSize.value)
  void load()
}

function handleDraftChange(doc: DocumentFilterQuery) {
  draftFilter.value = doc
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

function statusLabel(status: ReverseOrderStatus): string {
  switch (status) {
    case 'PROCESSING':
      return '处理中'
    case 'REFUNDED':
      return '已退款'
    case 'CLOSED':
      return '已关闭'
    default:
      return status
  }
}

function statusTone(status: ReverseOrderStatus): StatusBadgeTone {
  switch (status) {
    case 'REFUNDED':
      return 'success'
    case 'PROCESSING':
      return 'warning'
    default:
      return 'neutral'
  }
}

function reverseTypeLabel(type: ReverseType): string {
  switch (type) {
    case 'REFUND_ONLY':
      return '仅退款'
    case 'RETURN_REFUND':
      return '退货退款'
    default:
      return type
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
  <div class="reverse-order-list-view">
    <PageHeader title="逆向订单" subtitle="按逆向售后单维度查询与受控导出，时间范围语义为左闭右开 [from, to)" />

    <DocumentFilterBar
      :key="filterResetKey"
      :time-field-options="timeFieldOptions"
      :sort-by-options="sortByOptions"
      :loading="loading"
      @search="handleSearch"
      @reset="handleReset"
      @draft-change="handleDraftChange"
    >
      <div class="filter-item">
        <span class="filter-label">系统逆向单号</span>
        <a-input v-model:value="filters.reverseNo" class="filter-control" placeholder="系统逆向单号" allow-clear />
      </div>
      <div class="filter-item">
        <span class="filter-label">外部售后单号</span>
        <a-input
          v-model:value="filters.externalReverseNo"
          class="filter-control"
          placeholder="外部售后单号"
          allow-clear
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">关联订单ID</span>
        <a-input-number v-model:value="filters.orderId" class="filter-control" :min="1" placeholder="订单ID" />
      </div>
      <div class="filter-item">
        <span class="filter-label">状态</span>
        <a-select
          v-model:value="filters.status"
          class="filter-control"
          :options="statusOptions"
          placeholder="全部状态"
          allow-clear
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">逆向类型</span>
        <a-select
          v-model:value="filters.reverseType"
          class="filter-control"
          :options="reverseTypeOptions"
          placeholder="全部类型"
          allow-clear
        />
      </div>
    </DocumentFilterBar>

    <div class="apple-card table-card">
      <div class="table-toolbar">
        <span class="table-summary">共 {{ total }} 条逆向订单</span>
        <ExportCsvButton :url="REVERSE_ORDER_ENDPOINTS.export" :params="exportParams" />
      </div>

      <div v-if="!loading && rows.length === 0" class="empty-state">
        <a-empty :description="hasActiveFilters ? '当前筛选条件下无匹配记录' : '暂无数据'">
          <template #description>
            <div class="empty-description">
              <span class="empty-title">{{ hasActiveFilters ? '当前筛选条件下无匹配记录' : '暂无数据' }}</span>
              <span class="empty-hint">
                {{ hasActiveFilters ? '可调整筛选条件或重置后重试' : '尚未产生逆向订单' }}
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
        :scroll="{ x: 1800 }"
        row-key="reverseOrderId"
        size="small"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'status'">
            <StatusBadge :tone="statusTone(record.status)" :label="statusLabel(record.status)" />
          </template>
          <template v-else-if="column.key === 'refundAmount'">
            <MoneyText :cents="record.refundAmount" />
          </template>
          <template v-else-if="column.key === 'reverseType'">
            {{ reverseTypeLabel(record.reverseType) }}
          </template>
          <template v-else-if="column.key === 'hasItemDetail'">
            {{ record.hasItemDetail ? '是' : '否' }}
          </template>
          <template v-else-if="column.key === 'appliedAt'">{{ formatDateTime(record.appliedAt) }}</template>
          <template v-else-if="column.key === 'refundedAt'">{{ formatDateTime(record.refundedAt) }}</template>
          <template v-else-if="column.key === 'closedAt'">{{ formatDateTime(record.closedAt) }}</template>
          <template v-else-if="column.key === 'createdAt'">{{ formatDateTime(record.createdAt) }}</template>
          <template v-else-if="column.key === 'externalReverseNo'">
            {{ record.externalReverseNo ?? '-' }}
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
