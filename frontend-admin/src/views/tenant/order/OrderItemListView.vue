<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, type TableInstance } from 'element-plus'
import DocumentFilterBar from '@/components/DocumentFilterBar.vue'
import DocumentCountHint from '@/components/DocumentCountHint.vue'
import DocumentPager from '@/components/DocumentPager.vue'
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
import { buildDocumentFilterQuery } from '@/utils/documentExport'
import { createSummaryMethod } from '@/utils/tableSummary'
import { useTableSort } from '@/composables/useTableSort'
import OrderDetailDrawer from './components/OrderDetailDrawer.vue'
import DistributorDetailDrawer from '../distributor/components/DistributorDetailDrawer.vue'
import type { EntityId } from '@/api/types'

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

const filters = reactive({
  orderNo: '',
  externalOrderNo: '',
  distributorId: undefined as number | undefined,
  orderStatus: undefined as OrderStatus | undefined,
  settlementHold: undefined as boolean | undefined,
  externalSkuId: '',
  externalCategoryId: '',
})

function resetFilters() {
  filters.orderNo = ''
  filters.externalOrderNo = ''
  filters.distributorId = undefined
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
    ...buildDocumentFilterQuery(doc),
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
// 筛选栏当前草稿（未点「查询」前也实时同步），供导出使用
const draftFilter = ref<DocumentFilterQuery>({ ...defaultQuery })
const rows = ref<OrderItemRowView[]>([])
const count = ref<number | null>(null)
const countLoading = ref(false)
const pageNo = ref(1)
const pageSize = ref(20)
const loading = ref(false)
const hasNext = computed(() => rows.value.length >= pageSize.value)
const summaryMethod = createSummaryMethod({
  moneyProps: ['paidAmount', 'commissionableAmount', 'refundedAmount'],
  countProps: ['quantity', 'refundedQuantity'],
})
const filterResetKey = ref(0)
const tableRef = ref<TableInstance>()
const detailOpen = ref(false)
const detailOrderId = ref<EntityId | null>(null)
const distributorDetailOpen = ref(false)
const distributorDetailId = ref<EntityId | null>(null)

const { sortBy, sortDir, defaultSort, handleSortChange, resetSort } = useTableSort({
  defaultSortBy: 'createdAt',
  defaultSortDir: 'DESC',
  onChange: (nextSortBy, nextSortDir) => {
    appliedQuery.value = { ...appliedQuery.value, sortBy: nextSortBy, sortDir: nextSortDir }
    draftFilter.value = { ...draftFilter.value, sortBy: nextSortBy, sortDir: nextSortDir }
    pageNo.value = 1
    void load()
  },
})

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

const exportParams = computed(() => {
  const { pageNo: _pageNo, pageSize: _pageSize, ...rest } = buildQuery(draftFilter.value, 1, pageSize.value)
  return rest
})

async function load() {
  loading.value = true
  try {
    const result = await fetchOrderItems({ ...appliedQuery.value, withTotal: false })
    rows.value = result.items ?? []
    count.value = null
  } catch (error) {
    rows.value = []
    count.value = null
    ElMessage.error(error instanceof Error && error.message ? error.message : '订单行明细加载失败')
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
  resetSort(tableRef.value)
  const next = { ...doc, sortBy: sortBy.value, sortDir: sortDir.value }
  draftFilter.value = next
  pageNo.value = 1
  appliedQuery.value = buildQuery(next, 1, pageSize.value)
  void load()
}

function handleResetAll() {
  filterResetKey.value += 1
  resetFilters()
  resetSort(tableRef.value)
  draftFilter.value = { ...defaultQuery }
  pageNo.value = 1
  appliedQuery.value = buildQuery(defaultQuery, 1, pageSize.value)
  void load()
}

function handlePrevPage() {
  if (pageNo.value <= 1) return
  pageNo.value -= 1
  appliedQuery.value = { ...appliedQuery.value, pageNo: pageNo.value, pageSize: pageSize.value }
  void load()
}

function handleNextPage() {
  if (!hasNext.value) return
  pageNo.value += 1
  appliedQuery.value = { ...appliedQuery.value, pageNo: pageNo.value, pageSize: pageSize.value }
  void load()
}

function handleSizeChange(size: number) {
  pageSize.value = size
  pageNo.value = 1
  appliedQuery.value = { ...appliedQuery.value, pageNo: 1, pageSize: size }
  void load()
}

function handleJumpPage(page: number) {
  pageNo.value = page
  appliedQuery.value = { ...appliedQuery.value, pageNo: page, pageSize: pageSize.value }
  void load()
}

async function loadCount() {
  if (countLoading.value) return
  countLoading.value = true
  try {
    const result = await fetchOrderItems({
      ...appliedQuery.value,
      pageNo: 1,
      pageSize: 1,
      withTotal: true,
    })
    count.value = result.total ?? 0
  } catch (error) {
    ElMessage.error(error instanceof Error && error.message ? error.message : '查询总条数失败')
  } finally {
    countLoading.value = false
  }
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

function openOrderDetail(orderId: EntityId) {
  detailOrderId.value = orderId
  detailOpen.value = true
}

function openDistributorDetail(distributorId: EntityId) {
  distributorDetailId.value = distributorId
  distributorDetailOpen.value = true
}

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="order-item-list-view document-page">
    <PageHeader title="订单行明细" subtitle="按订单行维度查询与受控导出，时间范围语义为左闭右开 [from, to)" />

    <DocumentFilterBar
      :key="filterResetKey"
      :time-field-options="timeFieldOptions"
      :sort-by="sortBy"
      :sort-dir="sortDir"
      :loading="loading"
      @search="handleSearch"
      @reset="handleReset"
      @draft-change="handleDraftChange"
    >
      <div class="filter-item">
        <span class="filter-label">系统订单号</span>
        <el-input v-model="filters.orderNo" class="filter-control" placeholder="系统订单号" clearable />
      </div>
      <div class="filter-item">
        <span class="filter-label">外部订单号</span>
        <el-input v-model="filters.externalOrderNo" class="filter-control" placeholder="外部订单号" clearable />
      </div>
      <div class="filter-item">
        <span class="filter-label">归因分销商ID</span>
        <el-input-number
          v-model="filters.distributorId"
          class="filter-control"
          :min="1"
          placeholder="分销商ID"
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">订单状态</span>
        <el-select
          v-model="filters.orderStatus"
          class="filter-control"
          placeholder="全部状态"
          clearable
        >
          <el-option
            v-for="option in orderStatusOptions"
            :key="option.value"
            :label="option.label"
            :value="option.value"
          />
        </el-select>
      </div>
      <div class="filter-item">
        <span class="filter-label">结算挂起</span>
        <el-select
          v-model="filters.settlementHold"
          class="filter-control"
          placeholder="全部"
          clearable
        >
          <el-option
            v-for="option in settlementHoldOptions"
            :key="String(option.value)"
            :label="option.label"
            :value="option.value"
          />
        </el-select>
      </div>
      <div class="filter-item">
        <span class="filter-label">外部SKU ID</span>
        <el-input v-model="filters.externalSkuId" class="filter-control" placeholder="外部SKU ID" clearable />
      </div>
      <div class="filter-item">
        <span class="filter-label">外部类目ID</span>
        <el-input
          v-model="filters.externalCategoryId"
          class="filter-control"
          placeholder="外部类目ID"
          clearable
        />
      </div>
    </DocumentFilterBar>

    <div class="apple-card table-card">
      <div class="table-toolbar">
        <ExportCsvButton :url="ORDER_ITEM_ENDPOINTS.export" :params="exportParams" />
      </div>

      <div v-if="!loading && rows.length === 0" class="empty-state">
        <el-empty>
          <template #description>
            <div class="empty-description">
              <span class="empty-title">{{ hasActiveFilters ? '当前筛选条件下无匹配记录' : '暂无数据' }}</span>
              <span class="empty-hint">
                {{ hasActiveFilters ? '可调整筛选条件或重置后重试' : '尚未产生订单行明细' }}
              </span>
            </div>
          </template>
          <el-button v-if="hasActiveFilters" @click="handleResetAll">重置筛选</el-button>
        </el-empty>
      </div>

      <el-table
        v-else
        ref="tableRef"
        v-loading="loading"
        class="apple-table"
        :data="rows"
        row-key="itemId"
        size="small"
        :default-sort="defaultSort"
        style="width: 100%"
        show-summary
        :summary-method="summaryMethod"
        @sort-change="handleSortChange"
      >
        <el-table-column prop="itemId" label="订单行ID" width="100" sortable="custom">
          <template #default="{ row }">
            <el-button link type="primary" size="small" class="id-link" @click="openOrderDetail(row.orderId)">
              {{ row.itemId }}
            </el-button>
          </template>
        </el-table-column>
        <el-table-column prop="orderNo" label="系统订单号" width="180" sortable="custom">
          <template #default="{ row }">
            <el-button link type="primary" size="small" class="id-link" @click="openOrderDetail(row.orderId)">
              {{ row.orderNo }}
            </el-button>
          </template>
        </el-table-column>
        <el-table-column prop="externalOrderNo" label="外部订单号" width="180" sortable="custom">
          <template #default="{ row }">{{ row.externalOrderNo ?? '-' }}</template>
        </el-table-column>
        <el-table-column prop="channelCode" label="渠道编码" width="110" sortable="custom">
          <template #default="{ row }">{{ row.channelCode ?? '-' }}</template>
        </el-table-column>
        <el-table-column prop="distributorId" label="归因分销商ID" width="120" sortable="custom">
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              size="small"
              class="id-link"
              @click="openDistributorDetail(row.distributorId)"
            >
              {{ row.distributorId }}
            </el-button>
          </template>
        </el-table-column>
        <el-table-column prop="orderStatus" label="订单状态" width="100" sortable="custom">
          <template #default="{ row }">
            <StatusBadge
              :tone="orderStatusTone(row.orderStatus)"
              :label="orderStatusLabel(row.orderStatus)"
            />
          </template>
        </el-table-column>
        <el-table-column prop="externalItemId" label="外部订单行ID" width="150" sortable="custom" />
        <el-table-column prop="externalSkuId" label="外部SKU ID" width="150" sortable="custom" />
        <el-table-column prop="externalCategoryId" label="外部类目ID" width="130" sortable="custom" />
        <el-table-column prop="skuName" label="SKU名称" width="200" show-overflow-tooltip sortable="custom" />
        <el-table-column prop="quantity" label="购买数量" width="90" sortable="custom" />
        <el-table-column prop="paidAmount" label="行实付金额（元）" width="140" align="right" sortable="custom">
          <template #default="{ row }">
            <MoneyText :cents="row.paidAmount" />
          </template>
        </el-table-column>
        <el-table-column prop="commissionableAmount" label="行分润基数（元）" width="140" align="right" sortable="custom">
          <template #default="{ row }">
            <MoneyText :cents="row.commissionableAmount" />
          </template>
        </el-table-column>
        <el-table-column prop="refundedQuantity" label="已退数量" width="90" sortable="custom" />
        <el-table-column prop="refundedAmount" label="已退金额（元）" width="130" align="right" sortable="custom">
          <template #default="{ row }">
            <MoneyText :cents="row.refundedAmount" />
          </template>
        </el-table-column>
        <el-table-column prop="paidAt" label="支付时间" width="170" sortable="custom">
          <template #default="{ row }">{{ formatDateTime(row.paidAt) }}</template>
        </el-table-column>
        <el-table-column prop="shippedAt" label="发货时间" width="170" sortable="custom">
          <template #default="{ row }">{{ formatDateTime(row.shippedAt) }}</template>
        </el-table-column>
        <el-table-column prop="receivedAt" label="确认收货时间" width="170" sortable="custom">
          <template #default="{ row }">{{ formatDateTime(row.receivedAt) }}</template>
        </el-table-column>
        <el-table-column prop="settledAt" label="实际结算时间" width="170" sortable="custom">
          <template #default="{ row }">{{ formatDateTime(row.settledAt) }}</template>
        </el-table-column>
        <el-table-column prop="closedAt" label="关闭时间" width="170" sortable="custom">
          <template #default="{ row }">{{ formatDateTime(row.closedAt) }}</template>
        </el-table-column>
        <el-table-column prop="createdAt" label="订单创建时间" width="170" sortable="custom">
          <template #default="{ row }">{{ formatDateTime(row.orderCreatedAt) }}</template>
        </el-table-column>
      </el-table>

      <div class="table-footer">
        <DocumentCountHint :count="count" :loading="countLoading" @request="loadCount" />
        <DocumentPager
          :page-no="pageNo"
          :has-next="hasNext"
          :page-size="pageSize"
          :loading="loading"
          @prev="handlePrevPage"
          @next="handleNextPage"
          @size-change="handleSizeChange"
          @jump="handleJumpPage"
        />
      </div>
    </div>

    <OrderDetailDrawer v-model:open="detailOpen" :order-id="detailOrderId" />
    <DistributorDetailDrawer
      :open="distributorDetailOpen"
      :distributor-id="distributorDetailId"
      @close="distributorDetailOpen = false"
    />
  </div>
</template>

<style scoped>
.id-link {
  padding: 0;
  font-variant-numeric: tabular-nums;
}

.filter-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.filter-label {
  color: var(--apple-text-secondary);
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
  justify-content: flex-end;
  margin-bottom: 12px;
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
  color: var(--apple-text);
  font-size: 14px;
  font-weight: 500;
}

.empty-hint {
  color: var(--apple-text-tertiary);
  font-size: 12px;
}

.table-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 12px;
}
</style>
