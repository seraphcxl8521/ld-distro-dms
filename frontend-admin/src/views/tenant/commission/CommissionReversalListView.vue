<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { ElMessage, type TableInstance } from 'element-plus'
import {
  COMMISSION_REVERSAL_TIME_FIELD_OPTIONS,
  REVERSAL_SOURCE_STATUS_LABELS,
  REVERSAL_SOURCE_STATUS_OPTIONS,
  listCommissionReversals,
  type CommissionReversalQuery,
  type CommissionReversalView,
  type ReversalSourceStatus,
} from '@/api/commissionRecord'
import { ApiError } from '@/api/http'
import type { EntityId, SortDir } from '@/api/types'
import DocumentFilterBar, { type DocumentFilterQuery } from '@/components/DocumentFilterBar.vue'
import DocumentCountHint from '@/components/DocumentCountHint.vue'
import DocumentPager from '@/components/DocumentPager.vue'
import ExportCsvButton from '@/components/ExportCsvButton.vue'
import MoneyText from '@/components/MoneyText.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import type { StatusBadgeTone } from '@/components/StatusBadge.vue'
import CommissionRecordDetailDrawer from './components/CommissionRecordDetailDrawer.vue'
import OrderDetailDrawer from '../order/components/OrderDetailDrawer.vue'
import OrderItemDetailDrawer from '../order/components/OrderItemDetailDrawer.vue'
import ReverseOrderDetailDrawer from '../order/components/ReverseOrderDetailDrawer.vue'
import DistributorDetailDrawer from '../distributor/components/DistributorDetailDrawer.vue'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import { formatLocalDateTime } from '@/utils/time'
import { hasPermission } from '@/utils/permission'
import { buildDocumentFilterQuery } from '@/utils/documentExport'
import { createSummaryMethod } from '@/utils/tableSummary'
import { useTableSort } from '@/composables/useTableSort'

interface FilterQuery {
  timeField: string
  from: string | undefined
  to: string | undefined
  sortBy: string
  sortDir: SortDir
}

const REVERSAL_TONE: Record<ReversalSourceStatus, StatusBadgeTone> = {
  FROZEN: 'warning',
  SETTLED: 'info',
}

const DEFAULTS: FilterQuery = {
  timeField: 'createdAt',
  from: undefined,
  to: undefined,
  sortBy: 'createdAt',
  sortDir: 'DESC',
}

const tenantAuth = useTenantAuthStore()
const canRead = computed(() => hasPermission(tenantAuth.permissions, 'commission:record:read'))

const loading = ref(false)
const reversals = ref<CommissionReversalView[]>([])
const errorMessage = ref('')
const filters = reactive<{
  orderId: number | null | undefined
  reverseOrderId: number | null | undefined
  beneficiaryDistributorId: number | null | undefined
  sourceStatus: ReversalSourceStatus | undefined
}>({
  orderId: undefined,
  reverseOrderId: undefined,
  beneficiaryDistributorId: undefined,
  sourceStatus: undefined,
})

const pagination = reactive({
  current: 1,
  pageSize: 20,
})
const count = ref<number | null>(null)
const countLoading = ref(false)
const hasNext = computed(() => reversals.value.length >= pagination.pageSize)
const summaryMethod = createSummaryMethod({ moneyProps: ['reversalAmount'] })

const tableRef = ref<TableInstance>()
const reverseOrderDetailOpen = ref(false)
const reverseOrderDetailId = ref<EntityId | null>(null)
const orderDetailOpen = ref(false)
const orderDetailId = ref<EntityId | null>(null)
const itemDetailOpen = ref(false)
const itemDetailId = ref<EntityId | null>(null)
const commissionRecordDetailOpen = ref(false)
const commissionRecordDetailId = ref<EntityId | null>(null)
const distributorDetailOpen = ref(false)
const distributorDetailId = ref<EntityId | null>(null)
const appliedQuery = ref<CommissionReversalQuery>({ ...DEFAULTS })
// 筛选栏当前草稿（未点「查询」前也实时同步），供导出使用
const draftFilter = ref<DocumentFilterQuery>({ ...DEFAULTS })
let requestSeq = 0

const { sortBy, sortDir, defaultSort, handleSortChange, resetSort } = useTableSort({
  defaultSortBy: 'createdAt',
  defaultSortDir: 'DESC',
  onChange: (nextSortBy, nextSortDir) => {
    appliedQuery.value = { ...appliedQuery.value, sortBy: nextSortBy, sortDir: nextSortDir }
    draftFilter.value = { ...draftFilter.value, sortBy: nextSortBy, sortDir: nextSortDir }
    pagination.current = 1
    void fetchReversals()
  },
})

const hasActiveFilters = computed(() => {
  const query = appliedQuery.value
  return Boolean(
    query.orderId !== undefined ||
      query.reverseOrderId !== undefined ||
      query.beneficiaryDistributorId !== undefined ||
      query.sourceStatus !== undefined ||
      query.from ||
      query.to ||
      query.timeField !== DEFAULTS.timeField ||
      query.sortBy !== DEFAULTS.sortBy ||
      query.sortDir !== DEFAULTS.sortDir,
  )
})

const emptyText = computed(() =>
  hasActiveFilters.value ? '当前筛选条件下无匹配记录' : '暂无分润冲正流水',
)

const exportParams = computed(() => {
  const { pageNo: _pageNo, pageSize: _pageSize, ...rest } = buildAppliedQuery(draftFilter.value)
  return { ...rest }
})

function formatDateTime(value: string | null | undefined): string {
  if (!value) return '-'
  return formatLocalDateTime(new Date(value)).replace('T', ' ') || value
}

async function fetchReversals() {
  const seq = ++requestSeq
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await listCommissionReversals({
      ...appliedQuery.value,
      pageNo: pagination.current,
      pageSize: pagination.pageSize,
      withTotal: false,
    })
    if (seq !== requestSeq) return
    reversals.value = result.items
    count.value = null
  } catch (error) {
    if (seq !== requestSeq) return
    reversals.value = []
    count.value = null
    errorMessage.value = error instanceof ApiError ? error.message : '加载分润冲正流水失败'
    ElMessage.error(errorMessage.value)
  } finally {
    if (seq === requestSeq) {
      loading.value = false
    }
  }
}

function buildAppliedQuery(query: FilterQuery): CommissionReversalQuery {
  return {
    ...buildDocumentFilterQuery(query),
    orderId: filters.orderId ?? undefined,
    reverseOrderId: filters.reverseOrderId ?? undefined,
    beneficiaryDistributorId: filters.beneficiaryDistributorId ?? undefined,
    sourceStatus: filters.sourceStatus,
  }
}

function handleSearch(query: FilterQuery) {
  appliedQuery.value = buildAppliedQuery(query)
  pagination.current = 1
  void fetchReversals()
}

function handleDraftChange(query: DocumentFilterQuery) {
  draftFilter.value = query
}

function handleReset(query: FilterQuery) {
  filters.orderId = undefined
  filters.reverseOrderId = undefined
  filters.beneficiaryDistributorId = undefined
  filters.sourceStatus = undefined
  resetSort(tableRef.value)
  const next = { ...query, sortBy: sortBy.value, sortDir: sortDir.value }
  draftFilter.value = next
  appliedQuery.value = next
  pagination.current = 1
  void fetchReversals()
}

function handlePrevPage() {
  if (pagination.current <= 1) return
  pagination.current -= 1
  void fetchReversals()
}

function handleNextPage() {
  if (!hasNext.value) return
  pagination.current += 1
  void fetchReversals()
}

function handleSizeChange(size: number) {
  pagination.pageSize = size
  pagination.current = 1
  void fetchReversals()
}

function handleJumpPage(page: number) {
  pagination.current = page
  void fetchReversals()
}

async function loadCount() {
  if (countLoading.value) return
  countLoading.value = true
  try {
    const result = await listCommissionReversals({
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

function openReverseOrderDetail(reverseOrderId: EntityId) {
  reverseOrderDetailId.value = reverseOrderId
  reverseOrderDetailOpen.value = true
}

function openOrderDetail(orderId: EntityId) {
  orderDetailId.value = orderId
  orderDetailOpen.value = true
}

function openOrderItemDetail(itemId: EntityId) {
  itemDetailId.value = itemId
  itemDetailOpen.value = true
}

function openCommissionRecordDetail(recordId: EntityId) {
  commissionRecordDetailId.value = recordId
  commissionRecordDetailOpen.value = true
}

function openDistributorDetail(distributorId: EntityId) {
  distributorDetailId.value = distributorId
  distributorDetailOpen.value = true
}

void fetchReversals()
</script>

<template>
  <div class="commission-reversal-page document-page">
    <PageHeader title="分润冲正" subtitle="只读查询分润冲正流水，支持统一时间筛选与受控 CSV 导出">
      <template #extra>
        <ExportCsvButton
          v-if="canRead"
          url="/commission/reversals/export"
          :params="exportParams"
        />
      </template>
    </PageHeader>

    <DocumentFilterBar
      :time-field-options="COMMISSION_REVERSAL_TIME_FIELD_OPTIONS"
      :sort-by="sortBy"
      :sort-dir="sortDir"
      :loading="loading"
      @search="handleSearch"
      @reset="handleReset"
      @draft-change="handleDraftChange"
    >
      <div class="extra-filter">
        <span class="extra-filter-label">原订单 ID</span>
        <el-input-number
          v-model="filters.orderId"
          class="extra-filter-input"
          :min="1"
          :precision="0"
          :controls="false"
          placeholder="原订单 ID"
        />
      </div>
      <div class="extra-filter">
        <span class="extra-filter-label">逆向订单 ID</span>
        <el-input-number
          v-model="filters.reverseOrderId"
          class="extra-filter-input"
          :min="1"
          :precision="0"
          :controls="false"
          placeholder="逆向订单 ID"
        />
      </div>
      <div class="extra-filter">
        <span class="extra-filter-label">受益分销商 ID</span>
        <el-input-number
          v-model="filters.beneficiaryDistributorId"
          class="extra-filter-input"
          :min="1"
          :precision="0"
          :controls="false"
          placeholder="受益分销商 ID"
        />
      </div>
      <div class="extra-filter">
        <span class="extra-filter-label">冲正来源状态</span>
        <el-select
          v-model="filters.sourceStatus"
          class="extra-filter-select"
          clearable
          placeholder="全部状态"
        >
          <el-option
            v-for="option in REVERSAL_SOURCE_STATUS_OPTIONS"
            :key="option.value"
            :label="option.label"
            :value="option.value"
          />
        </el-select>
      </div>
    </DocumentFilterBar>

    <div class="apple-card table-card">
      <el-alert
        v-if="errorMessage"
        class="page-alert"
        type="error"
        show-icon
        :closable="false"
        :title="errorMessage"
      />
      <el-table
        ref="tableRef"
        v-loading="loading"
        class="apple-table"
        :data="reversals"
        row-key="id"
        :default-sort="defaultSort"
        show-summary
        :summary-method="summaryMethod"
        @sort-change="handleSortChange"
      >
        <el-table-column prop="id" label="冲正流水 ID" width="140" sortable="custom">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.id }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="reverseOrderId" label="逆向订单 ID" width="130" sortable="custom">
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              size="small"
              class="id-link"
              @click="openReverseOrderDetail(row.reverseOrderId)"
            >
              {{ row.reverseOrderId }}
            </el-button>
          </template>
        </el-table-column>
        <el-table-column prop="orderId" label="原订单" width="150" sortable="custom">
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              size="small"
              class="id-link"
              @click="openOrderDetail(row.orderId)"
            >
              {{ row.orderId }}
            </el-button>
          </template>
        </el-table-column>
        <el-table-column prop="orderItemId" label="订单行 ID" width="140" sortable="custom">
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              size="small"
              class="id-link"
              @click="openOrderItemDetail(row.orderItemId)"
            >
              {{ row.orderItemId }}
            </el-button>
          </template>
        </el-table-column>
        <el-table-column prop="commissionRecordId" label="原分润明细 ID" width="140" sortable="custom">
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              size="small"
              class="id-link"
              @click="openCommissionRecordDetail(row.commissionRecordId)"
            >
              {{ row.commissionRecordId }}
            </el-button>
          </template>
        </el-table-column>
        <el-table-column prop="beneficiaryDistributorId" label="受益分销商 ID" width="140" sortable="custom">
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              size="small"
              class="id-link"
              @click="openDistributorDetail(row.beneficiaryDistributorId)"
            >
              {{ row.beneficiaryDistributorId }}
            </el-button>
          </template>
        </el-table-column>
        <el-table-column prop="reversalAmount" label="冲正金额" width="140" align="right" sortable="custom">
          <template #default="{ row }">
            <MoneyText :cents="row.reversalAmount" />
          </template>
        </el-table-column>
        <el-table-column prop="sourceStatus" label="冲正来源状态" width="160" sortable="custom">
          <template #default="{ row }">
            <StatusBadge
              :tone="REVERSAL_TONE[row.sourceStatus as ReversalSourceStatus]"
              :label="REVERSAL_SOURCE_STATUS_LABELS[row.sourceStatus as ReversalSourceStatus] ?? row.sourceStatus"
            />
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="冲正时间" width="180" sortable="custom">
          <template #default="{ row }">
            <span class="tabular-nums">{{ formatDateTime(row.createdAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="updatedAt" label="更新时间" width="180" sortable="custom">
          <template #default="{ row }">
            <span class="tabular-nums">{{ formatDateTime(row.updatedAt) }}</span>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty :description="emptyText" />
        </template>
      </el-table>

      <div class="table-footer">
        <DocumentCountHint :count="count" :loading="countLoading" @request="loadCount" />
        <DocumentPager
          :page-no="pagination.current"
          :has-next="hasNext"
          :page-size="pagination.pageSize"
          :loading="loading"
          @prev="handlePrevPage"
          @next="handleNextPage"
          @size-change="handleSizeChange"
          @jump="handleJumpPage"
        />
      </div>
    </div>

    <ReverseOrderDetailDrawer
      v-model:open="reverseOrderDetailOpen"
      :reverse-order-id="reverseOrderDetailId"
    />
    <OrderDetailDrawer v-model:open="orderDetailOpen" :order-id="orderDetailId" />
    <OrderItemDetailDrawer v-model:open="itemDetailOpen" :item-id="itemDetailId" />
    <CommissionRecordDetailDrawer
      v-model:open="commissionRecordDetailOpen"
      :record-id="commissionRecordDetailId"
    />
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

.secondary-link {
  color: var(--apple-text-secondary);
}

.extra-filter {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.extra-filter-label {
  color: var(--apple-text-secondary);
  font-size: 12px;
  font-weight: 500;
  line-height: 18px;
}

.extra-filter-input {
  width: 156px;
}

.extra-filter-select {
  width: 160px;
}

.page-alert {
  margin-bottom: 12px;
}

.id-stack {
  display: flex;
  flex-direction: column;
  gap: 2px;
  line-height: 18px;
}

.secondary {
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
