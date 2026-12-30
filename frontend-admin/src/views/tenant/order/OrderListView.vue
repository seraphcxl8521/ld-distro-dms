<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, type TableInstance } from 'element-plus'
import { ApiError, type ExportQueryParams } from '@/api/http'
import {
  listTenantOrders,
  ORDER_STATUS_OPTIONS,
  ORDER_TIME_FIELD_OPTIONS,
  type OrderStatus,
  type OrderSummary,
  type TenantOrderQuery,
} from '@/api/order'
import DocumentFilterBar, { type DocumentFilterQuery } from '@/components/DocumentFilterBar.vue'
import DocumentCountHint from '@/components/DocumentCountHint.vue'
import DocumentPager from '@/components/DocumentPager.vue'
import ExportCsvButton from '@/components/ExportCsvButton.vue'
import MoneyText from '@/components/MoneyText.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { buildDocumentFilterQuery } from '@/utils/documentExport'
import { createSummaryMethod } from '@/utils/tableSummary'
import { useTableSort } from '@/composables/useTableSort'
import OrderDetailDrawer from './components/OrderDetailDrawer.vue'
import DistributorDetailDrawer from '../distributor/components/DistributorDetailDrawer.vue'
import type { EntityId } from '@/api/types'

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
const count = ref<number | null>(null)
const countLoading = ref(false)
const pageNo = ref(1)
const pageSize = ref(20)
const hasNext = computed(() => items.value.length >= pageSize.value)
const summaryMethod = createSummaryMethod({
  moneyProps: ['totalPaidAmount', 'freightAmount', 'commissionableAmount', 'refundedAmount'],
})
let requestSeq = 0

const detailOpen = ref(false)
const detailOrderId = ref<number | null>(null)
const distributorDetailOpen = ref(false)
const distributorDetailId = ref<EntityId | null>(null)
const tableRef = ref<TableInstance>()

const { sortBy, sortDir, defaultSort, handleSortChange, resetSort } = useTableSort({
  defaultSortBy: 'createdAt',
  defaultSortDir: 'DESC',
  onChange: (nextSortBy, nextSortDir) => {
    appliedQuery.value = { ...appliedQuery.value, sortBy: nextSortBy, sortDir: nextSortDir }
    draftFilter.value = { ...draftFilter.value, sortBy: nextSortBy, sortDir: nextSortDir }
    pageNo.value = 1
    void loadOrders()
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

async function loadOrders() {
  const seq = ++requestSeq
  loading.value = true
  try {
    const result = await listTenantOrders({
      ...appliedQuery.value,
      pageNo: pageNo.value,
      pageSize: pageSize.value,
      withTotal: false,
    })
    if (seq !== requestSeq) return
    items.value = result.items ?? []
    count.value = null
  } catch (error) {
    if (seq !== requestSeq) return
    items.value = []
    count.value = null
    ElMessage.error(error instanceof ApiError ? error.message : '分销订单加载失败，请稍后重试')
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
  resetSort(tableRef.value)
  const next = { ...doc, sortBy: sortBy.value, sortDir: sortDir.value }
  draftFilter.value = next
  appliedQuery.value = {
    ...createDefaultQuery(),
    timeField: next.timeField,
    from: next.from,
    to: next.to,
    sortBy: next.sortBy,
    sortDir: next.sortDir,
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
  resetSort(tableRef.value)
  draftFilter.value = { ...draftFilter.value, sortBy: sortBy.value, sortDir: sortDir.value }
  appliedQuery.value = createDefaultQuery()
  pageNo.value = 1
  void loadOrders()
}

function handlePrevPage() {
  if (pageNo.value <= 1) return
  pageNo.value -= 1
  void loadOrders()
}

function handleNextPage() {
  if (!hasNext.value) return
  pageNo.value += 1
  void loadOrders()
}

function handleSizeChange(size: number) {
  pageSize.value = size
  pageNo.value = 1
  void loadOrders()
}

function handleJumpPage(page: number) {
  pageNo.value = page
  void loadOrders()
}

async function loadCount() {
  if (countLoading.value) return
  countLoading.value = true
  try {
    const result = await listTenantOrders({
      ...appliedQuery.value,
      pageNo: 1,
      pageSize: 1,
      withTotal: true,
    })
    count.value = result.total ?? 0
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '查询总条数失败，请稍后重试')
  } finally {
    countLoading.value = false
  }
}

function openDetail(orderId: number) {
  detailOrderId.value = orderId
  detailOpen.value = true
}

function openDistributorDetail(distributorId: EntityId) {
  distributorDetailId.value = distributorId
  distributorDetailOpen.value = true
}

onMounted(() => {
  void loadOrders()
})
</script>

<template>
  <div class="order-list-page document-page">
    <PageHeader title="分销订单" subtitle="查看分销订单主信息、金额、结算时间节点与归因快照，支持受控 CSV 导出">
      <template #extra>
        <ExportCsvButton url="/orders/export" :params="exportParams" channel="tenant" />
      </template>
    </PageHeader>

    <DocumentFilterBar
      :key="filterResetKey"
      :time-field-options="ORDER_TIME_FIELD_OPTIONS"
      default-time-field="createdAt"
      :sort-by="sortBy"
      :sort-dir="sortDir"
      :loading="loading"
      @search="handleSearch"
      @reset="handleReset"
      @draft-change="handleDraftChange"
    >
      <div class="filter-item">
        <span class="filter-label">系统订单号</span>
        <el-input v-model="businessFilters.orderNo" clearable placeholder="模糊查询" class="filter-input" />
      </div>
      <div class="filter-item">
        <span class="filter-label">外部订单号</span>
        <el-input
          v-model="businessFilters.externalOrderNo"
          clearable
          placeholder="模糊查询"
          class="filter-input"
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">分销商ID</span>
        <el-input-number
          v-model="businessFilters.distributorId"
          :min="1"
          :precision="0"
          :controls="false"
          placeholder="精确匹配"
          class="filter-number"
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">订单状态</span>
        <el-select
          v-model="businessFilters.orderStatus"
          clearable
          placeholder="全部"
          class="filter-select-wide"
        >
          <el-option
            v-for="item in ORDER_STATUS_OPTIONS"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
      </div>
      <div class="filter-item">
        <span class="filter-label">结算挂起</span>
        <el-select
          v-model="businessFilters.settlementHold"
          clearable
          placeholder="全部"
          class="filter-select"
        >
          <el-option
            v-for="item in SETTLEMENT_HOLD_OPTIONS"
            :key="String(item.value)"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
      </div>
    </DocumentFilterBar>

    <div class="apple-card table-card">
      <div v-if="!loading && items.length === 0" class="empty-state">
        <el-empty :description="hasActiveFilters ? '当前筛选条件下无匹配记录' : '暂无数据'">
          <template #description>
            <div class="empty-description">
              <span class="empty-title">{{ hasActiveFilters ? '当前筛选条件下无匹配记录' : '暂无数据' }}</span>
              <span class="empty-hint">
                {{ hasActiveFilters ? '可调整筛选条件或重置后重试' : '尚未产生分销订单' }}
              </span>
            </div>
          </template>
          <el-button v-if="hasActiveFilters" @click="handleResetAll">重置筛选</el-button>
        </el-empty>
      </div>

      <template v-else>
        <el-table
          ref="tableRef"
          v-loading="loading"
          class="apple-table"
          :data="items"
          row-key="orderId"
          size="small"
          :default-sort="defaultSort"
          style="width: 100%"
          show-summary
          :summary-method="summaryMethod"
          @sort-change="handleSortChange"
        >
          <el-table-column prop="orderNo" label="系统订单号" width="180" fixed="left" sortable="custom">
            <template #default="{ row }">
              <el-button link type="primary" size="small" class="order-no-link" @click="openDetail(row.orderId)">
                {{ row.orderNo }}
              </el-button>
            </template>
          </el-table-column>
          <el-table-column prop="orderId" label="订单ID" width="100" sortable="custom">
            <template #default="{ row }">
              <span class="tabular-nums">{{ row.orderId }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="externalOrderNo" label="外部订单号" width="170" sortable="custom">
            <template #default="{ row }">
              <span class="tabular-nums">{{ row.externalOrderNo || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="channelCode" label="渠道编码" width="110" sortable="custom">
            <template #default="{ row }">
              <span class="tabular-nums">{{ row.channelCode || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="distributorId" label="分销商ID" width="110" align="right" sortable="custom">
            <template #default="{ row }">
              <el-button link type="primary" size="small" class="id-link" @click="openDistributorDetail(row.distributorId)">
                {{ row.distributorId }}
              </el-button>
            </template>
          </el-table-column>
          <el-table-column prop="isSelfPurchase" label="是否自购" width="90" sortable="custom">
            <template #default="{ row }">
              <StatusBadge :tone="row.isSelfPurchase ? 'info' : 'neutral'">
                {{ row.isSelfPurchase ? '是' : '否' }}
              </StatusBadge>
            </template>
          </el-table-column>
          <el-table-column prop="totalPaidAmount" label="实付总额" width="120" align="right" sortable="custom">
            <template #default="{ row }">
              <MoneyText :cents="row.totalPaidAmount" />
            </template>
          </el-table-column>
          <el-table-column prop="freightAmount" label="运费" width="100" align="right" sortable="custom">
            <template #default="{ row }">
              <MoneyText :cents="row.freightAmount" :colorize="false" />
            </template>
          </el-table-column>
          <el-table-column prop="commissionableAmount" label="可分润金额" width="120" align="right" sortable="custom">
            <template #default="{ row }">
              <MoneyText :cents="row.commissionableAmount" :colorize="false" />
            </template>
          </el-table-column>
          <el-table-column prop="refundedAmount" label="已退金额" width="110" align="right" sortable="custom">
            <template #default="{ row }">
              <MoneyText :cents="row.refundedAmount" />
            </template>
          </el-table-column>
          <el-table-column prop="orderStatus" label="订单状态" width="100" sortable="custom">
            <template #default="{ row }">
              <StatusBadge
                :tone="orderStatusMeta(row.orderStatus).tone"
                :label="orderStatusMeta(row.orderStatus).label"
              />
            </template>
          </el-table-column>
          <el-table-column prop="settlementHold" label="结算挂起" width="100" sortable="custom">
            <template #default="{ row }">
              <StatusBadge :tone="row.settlementHold ? 'warning' : 'success'">
                {{ row.settlementHold ? '挂起' : '正常' }}
              </StatusBadge>
            </template>
          </el-table-column>
          <el-table-column prop="paidAt" label="支付时间" width="170" sortable="custom">
            <template #default="{ row }">
              <span class="tabular-nums">{{ formatDateTime(row.paidAt) }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="shippedAt" label="发货时间" width="170" sortable="custom">
            <template #default="{ row }">
              <span class="tabular-nums">{{ formatDateTime(row.shippedAt) }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="receivedAt" label="确认收货时间" width="170" sortable="custom">
            <template #default="{ row }">
              <span class="tabular-nums">{{ formatDateTime(row.receivedAt) }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="expectedSettleAt" label="预计结算时间" width="170" sortable="custom">
            <template #default="{ row }">
              <span class="tabular-nums">{{ formatDateTime(row.expectedSettleAt) }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="settledAt" label="实际结算时间" width="170" sortable="custom">
            <template #default="{ row }">
              <span class="tabular-nums">{{ formatDateTime(row.settledAt) }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="closedAt" label="关闭时间" width="170" sortable="custom">
            <template #default="{ row }">
              <span class="tabular-nums">{{ formatDateTime(row.closedAt) }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="createdAt" label="创建时间" width="170" sortable="custom">
            <template #default="{ row }">
              <span class="tabular-nums">{{ formatDateTime(row.createdAt) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="100" fixed="right" align="right">
            <template #default="{ row }">
              <el-button link type="primary" size="small" @click="openDetail(row.orderId)">查看详情</el-button>
            </template>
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
      </template>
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
  color: var(--apple-text-secondary);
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

.table-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 12px;
}

.order-no-link {
  padding: 0;
  font-variant-numeric: tabular-nums;
}

.id-link {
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
  color: var(--apple-text);
  font-size: 14px;
  font-weight: 500;
}

.empty-hint {
  color: var(--apple-text-tertiary);
  font-size: 12px;
}
</style>
