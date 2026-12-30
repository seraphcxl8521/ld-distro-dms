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
  REVERSE_ORDER_ENDPOINTS,
  fetchReverseOrders,
  type ReverseOrderQuery,
  type ReverseOrderStatus,
  type ReverseOrderSummaryView,
  type ReverseType,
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
  { label: '售后申请时间', value: 'appliedAt' },
  { label: '退款完成时间', value: 'refundedAt' },
  { label: '关闭时间', value: 'closedAt' },
]

const statusOptions = [
  { label: '处理中', value: 'PROCESSING' },
  { label: '已退款', value: 'REFUNDED' },
  { label: '已关闭', value: 'CLOSED' },
]

const reverseTypeOptions = [
  { label: '仅退款', value: 'REFUND_ONLY' },
  { label: '退货退款', value: 'RETURN_REFUND' },
]

const filters = reactive({
  reverseNo: '',
  externalReverseNo: '',
  orderId: undefined as number | undefined,
  status: undefined as ReverseOrderStatus | undefined,
  reverseType: undefined as ReverseType | undefined,
})

function resetFilters() {
  filters.reverseNo = ''
  filters.externalReverseNo = ''
  filters.orderId = undefined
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

const appliedQuery = ref<ReverseOrderQuery>(buildQuery(defaultQuery, 1, 20))
// 筛选栏当前草稿（未点「查询」前也实时同步），供导出使用
const draftFilter = ref<DocumentFilterQuery>({ ...defaultQuery })
const rows = ref<ReverseOrderSummaryView[]>([])
const count = ref<number | null>(null)
const countLoading = ref(false)
const pageNo = ref(1)
const pageSize = ref(20)
const loading = ref(false)
const hasNext = computed(() => rows.value.length >= pageSize.value)
const summaryMethod = createSummaryMethod({ moneyProps: ['refundAmount'] })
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
    q.reverseNo ||
      q.externalReverseNo ||
      q.orderId !== undefined ||
      q.status ||
      q.reverseType ||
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
    const result = await fetchReverseOrders({ ...appliedQuery.value, withTotal: false })
    rows.value = result.items ?? []
    count.value = null
  } catch (error) {
    rows.value = []
    count.value = null
    ElMessage.error(error instanceof Error && error.message ? error.message : '逆向订单加载失败')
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
    const result = await fetchReverseOrders({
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
  <div class="reverse-order-list-view document-page">
    <PageHeader title="逆向订单" subtitle="按逆向售后单维度查询与受控导出，时间范围语义为左闭右开 [from, to)" />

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
        <span class="filter-label">系统逆向单号</span>
        <el-input v-model="filters.reverseNo" class="filter-control" placeholder="系统逆向单号" clearable />
      </div>
      <div class="filter-item">
        <span class="filter-label">外部售后单号</span>
        <el-input
          v-model="filters.externalReverseNo"
          class="filter-control"
          placeholder="外部售后单号"
          clearable
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">关联订单ID</span>
        <el-input-number
          v-model="filters.orderId"
          class="filter-control"
          :min="1"
          placeholder="订单ID"
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">状态</span>
        <el-select
          v-model="filters.status"
          class="filter-control"
          placeholder="全部状态"
          clearable
        >
          <el-option
            v-for="option in statusOptions"
            :key="option.value"
            :label="option.label"
            :value="option.value"
          />
        </el-select>
      </div>
      <div class="filter-item">
        <span class="filter-label">逆向类型</span>
        <el-select
          v-model="filters.reverseType"
          class="filter-control"
          placeholder="全部类型"
          clearable
        >
          <el-option
            v-for="option in reverseTypeOptions"
            :key="option.value"
            :label="option.label"
            :value="option.value"
          />
        </el-select>
      </div>
    </DocumentFilterBar>

    <div class="apple-card table-card">
      <div class="table-toolbar">
        <ExportCsvButton :url="REVERSE_ORDER_ENDPOINTS.export" :params="exportParams" />
      </div>

      <div v-if="!loading && rows.length === 0" class="empty-state">
        <el-empty>
          <template #description>
            <div class="empty-description">
              <span class="empty-title">{{ hasActiveFilters ? '当前筛选条件下无匹配记录' : '暂无数据' }}</span>
              <span class="empty-hint">
                {{ hasActiveFilters ? '可调整筛选条件或重置后重试' : '尚未产生逆向订单' }}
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
        row-key="reverseOrderId"
        size="small"
        :default-sort="defaultSort"
        style="width: 100%"
        show-summary
        :summary-method="summaryMethod"
        @sort-change="handleSortChange"
      >
        <el-table-column prop="reverseOrderId" label="逆向单ID" width="110" sortable="custom" />
        <el-table-column prop="reverseNo" label="系统逆向单号" width="190" sortable="custom" />
        <el-table-column prop="externalReverseNo" label="外部售后单号" width="190" sortable="custom">
          <template #default="{ row }">{{ row.externalReverseNo ?? '-' }}</template>
        </el-table-column>
        <el-table-column prop="orderId" label="关联订单ID" width="120" sortable="custom">
          <template #default="{ row }">
            <el-button link type="primary" size="small" class="id-link" @click="openOrderDetail(row.orderId)">
              {{ row.orderId }}
            </el-button>
          </template>
        </el-table-column>
        <el-table-column prop="distributorId" label="分销商ID" width="120">
          <template #default="{ row }">
            <el-button
              v-if="row.distributorId"
              link
              type="primary"
              size="small"
              class="id-link"
              @click="openDistributorDetail(row.distributorId)"
            >
              {{ row.distributorId }}
            </el-button>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column prop="reverseType" label="逆向类型" width="120" sortable="custom">
          <template #default="{ row }">{{ reverseTypeLabel(row.reverseType) }}</template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="110" sortable="custom">
          <template #default="{ row }">
            <StatusBadge :tone="statusTone(row.status)" :label="statusLabel(row.status)" />
          </template>
        </el-table-column>
        <el-table-column prop="refundAmount" label="退款金额（元）" width="140" align="right" sortable="custom">
          <template #default="{ row }">
            <MoneyText :cents="row.refundAmount" />
          </template>
        </el-table-column>
        <el-table-column prop="hasItemDetail" label="是否含行明细" width="120" sortable="custom">
          <template #default="{ row }">{{ row.hasItemDetail ? '是' : '否' }}</template>
        </el-table-column>
        <el-table-column prop="appliedAt" label="售后申请时间" width="170" sortable="custom">
          <template #default="{ row }">{{ formatDateTime(row.appliedAt) }}</template>
        </el-table-column>
        <el-table-column prop="refundedAt" label="退款完成时间" width="170" sortable="custom">
          <template #default="{ row }">{{ formatDateTime(row.refundedAt) }}</template>
        </el-table-column>
        <el-table-column prop="closedAt" label="关闭时间" width="170" sortable="custom">
          <template #default="{ row }">{{ formatDateTime(row.closedAt) }}</template>
        </el-table-column>
        <el-table-column prop="createdAt" label="创建时间" width="170" sortable="custom">
          <template #default="{ row }">{{ formatDateTime(row.createdAt) }}</template>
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
