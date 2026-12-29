<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { ElMessage, type TableInstance } from 'element-plus'
import {
  COMMISSION_RECORD_TIME_FIELD_OPTIONS,
  COMMISSION_STATUS_LABELS,
  COMMISSION_STATUS_OPTIONS,
  COMMISSION_TYPE_LABELS,
  COMMISSION_TYPE_OPTIONS,
  listCommissionRecords,
  type CommissionRecordQuery,
  type CommissionRecordView,
  type CommissionStatus,
  type CommissionType,
} from '@/api/commissionRecord'
import { ApiError } from '@/api/http'
import type { SortDir } from '@/api/types'
import DocumentFilterBar, { type DocumentFilterQuery } from '@/components/DocumentFilterBar.vue'
import ExportCsvButton from '@/components/ExportCsvButton.vue'
import MoneyText from '@/components/MoneyText.vue'
import PageHeader from '@/components/PageHeader.vue'
import PercentText from '@/components/PercentText.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import type { StatusBadgeTone } from '@/components/StatusBadge.vue'
import CommissionRecordDetailDrawer from './components/CommissionRecordDetailDrawer.vue'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import { formatLocalDateTime } from '@/utils/time'
import { hasPermission } from '@/utils/permission'
import { buildDocumentFilterQuery } from '@/utils/documentExport'
import { useTableSort } from '@/composables/useTableSort'

interface FilterQuery {
  timeField: string
  from: string | undefined
  to: string | undefined
  sortBy: string
  sortDir: SortDir
}

const STATUS_TONE: Record<CommissionStatus, StatusBadgeTone> = {
  PENDING: 'warning',
  SETTLED: 'success',
  FULLY_REVERSED: 'error',
}

const TYPE_TONE: Record<CommissionType, StatusBadgeTone> = {
  DIRECT: 'info',
  INDIRECT: 'neutral',
  TIER_DIFF: 'warning',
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
const records = ref<CommissionRecordView[]>([])
const errorMessage = ref('')
const filters = reactive<{
  orderId: number | null | undefined
  beneficiaryDistributorId: number | null | undefined
  status: CommissionStatus | undefined
  commissionType: CommissionType | undefined
}>({
  orderId: undefined,
  beneficiaryDistributorId: undefined,
  status: undefined,
  commissionType: undefined,
})

const pagination = reactive({
  current: 1,
  pageSize: 20,
  total: 0,
})

const appliedQuery = ref<CommissionRecordQuery>({ ...DEFAULTS })
// 筛选栏当前草稿（未点「查询」前也实时同步），供导出使用
const draftFilter = ref<DocumentFilterQuery>({ ...DEFAULTS })
let requestSeq = 0

const detailOpen = ref(false)
const detailRecordId = ref<number | null>(null)
const tableRef = ref<TableInstance>()

const { sortBy, sortDir, defaultSort, handleSortChange, resetSort } = useTableSort({
  defaultSortBy: 'createdAt',
  defaultSortDir: 'DESC',
  onChange: (nextSortBy, nextSortDir) => {
    appliedQuery.value = { ...appliedQuery.value, sortBy: nextSortBy, sortDir: nextSortDir }
    draftFilter.value = { ...draftFilter.value, sortBy: nextSortBy, sortDir: nextSortDir }
    pagination.current = 1
    void fetchRecords()
  },
})

const hasActiveFilters = computed(() => {
  const query = appliedQuery.value
  return Boolean(
    filtersAreApplied() ||
      query.from ||
      query.to ||
      query.timeField !== DEFAULTS.timeField ||
      query.sortBy !== DEFAULTS.sortBy ||
      query.sortDir !== DEFAULTS.sortDir,
  )
})

function filtersAreApplied(): boolean {
  const query = appliedQuery.value
  return Boolean(
    query.orderId !== undefined ||
      query.beneficiaryDistributorId !== undefined ||
      query.status !== undefined ||
      query.commissionType !== undefined,
  )
}

const emptyText = computed(() =>
  hasActiveFilters.value ? '当前筛选条件下无匹配记录' : '暂无分润明细',
)

const exportParams = computed(() => {
  const { pageNo: _pageNo, pageSize: _pageSize, ...rest } = buildAppliedQuery(draftFilter.value)
  return { ...rest }
})

function formatDateTime(value: string | null | undefined): string {
  if (!value) return '-'
  return formatLocalDateTime(new Date(value)).replace('T', ' ') || value
}

async function fetchRecords() {
  const seq = ++requestSeq
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await listCommissionRecords({
      ...appliedQuery.value,
      pageNo: pagination.current,
      pageSize: pagination.pageSize,
    })
    if (seq !== requestSeq) return
    records.value = result.items
    pagination.total = result.total
  } catch (error) {
    if (seq !== requestSeq) return
    records.value = []
    pagination.total = 0
    errorMessage.value = error instanceof ApiError ? error.message : '加载分润明细失败'
    ElMessage.error(errorMessage.value)
  } finally {
    if (seq === requestSeq) {
      loading.value = false
    }
  }
}

function buildAppliedQuery(query: FilterQuery): CommissionRecordQuery {
  return {
    ...buildDocumentFilterQuery(query),
    orderId: filters.orderId ?? undefined,
    beneficiaryDistributorId: filters.beneficiaryDistributorId ?? undefined,
    status: filters.status,
    commissionType: filters.commissionType,
  }
}

function handleSearch(query: FilterQuery) {
  appliedQuery.value = buildAppliedQuery(query)
  pagination.current = 1
  void fetchRecords()
}

function handleDraftChange(query: DocumentFilterQuery) {
  draftFilter.value = query
}

function handleReset(query: FilterQuery) {
  filters.orderId = undefined
  filters.beneficiaryDistributorId = undefined
  filters.status = undefined
  filters.commissionType = undefined
  resetSort(tableRef.value)
  const next = { ...query, sortBy: sortBy.value, sortDir: sortDir.value }
  draftFilter.value = next
  appliedQuery.value = next
  pagination.current = 1
  void fetchRecords()
}

function handleCurrentChange(page: number) {
  pagination.current = page
  void fetchRecords()
}

function handleSizeChange(size: number) {
  pagination.pageSize = size
  pagination.current = 1
  void fetchRecords()
}

function openDetail(recordId: number) {
  detailRecordId.value = recordId
  detailOpen.value = true
}

void fetchRecords()
</script>

<template>
  <div class="commission-record-page">
    <PageHeader title="分润明细" subtitle="只读查询正向分润明细，支持统一时间筛选与受控 CSV 导出">
      <template #extra>
        <ExportCsvButton
          v-if="canRead"
          url="/commission/records/export"
          :params="exportParams"
        />
      </template>
    </PageHeader>

    <DocumentFilterBar
      :time-field-options="COMMISSION_RECORD_TIME_FIELD_OPTIONS"
      :sort-by="sortBy"
      :sort-dir="sortDir"
      :loading="loading"
      @search="handleSearch"
      @reset="handleReset"
      @draft-change="handleDraftChange"
    >
      <div class="extra-filter">
        <span class="extra-filter-label">订单 ID</span>
        <el-input-number
          v-model="filters.orderId"
          class="extra-filter-input"
          :min="1"
          :precision="0"
          :controls="false"
          placeholder="关联订单 ID"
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
        <span class="extra-filter-label">分润状态</span>
        <el-select
          v-model="filters.status"
          class="extra-filter-select"
          clearable
          placeholder="全部状态"
        >
          <el-option
            v-for="option in COMMISSION_STATUS_OPTIONS"
            :key="option.value"
            :label="option.label"
            :value="option.value"
          />
        </el-select>
      </div>
      <div class="extra-filter">
        <span class="extra-filter-label">分润类型</span>
        <el-select
          v-model="filters.commissionType"
          class="extra-filter-select"
          clearable
          placeholder="全部类型"
        >
          <el-option
            v-for="option in COMMISSION_TYPE_OPTIONS"
            :key="option.value"
            :label="option.label"
            :value="option.value"
          />
        </el-select>
      </div>
    </DocumentFilterBar>

    <div class="apple-card">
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
        :data="records"
        row-key="id"
        :default-sort="defaultSort"
        @sort-change="handleSortChange"
      >
        <el-table-column prop="id" label="明细 ID" width="130" sortable="custom">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.id }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="orderId" label="关联分销订单 / 订单行" width="190" sortable="custom">
          <template #default="{ row }">
            <div class="id-stack tabular-nums">
              <span>订单 {{ row.orderId }}</span>
              <span class="secondary">订单行 {{ row.orderItemId }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="beneficiaryDistributorId" label="受益分销商 ID" width="140" sortable="custom">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.beneficiaryDistributorId }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="commissionType" label="分润类型 / 层级" width="160" sortable="custom">
          <template #default="{ row }">
            <div class="type-stack">
              <StatusBadge
                :tone="TYPE_TONE[row.commissionType as CommissionType]"
                :label="COMMISSION_TYPE_LABELS[row.commissionType as CommissionType] ?? row.commissionType"
              />
              <span class="depth-text tabular-nums">第 {{ row.depthLevel }} 层</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="commissionableAmount" label="分润基数" width="130" align="right" sortable="custom">
          <template #default="{ row }">
            <MoneyText :cents="row.commissionableAmount" :colorize="false" />
          </template>
        </el-table-column>
        <el-table-column prop="rateBps" label="分润比例" width="110" align="right" sortable="custom">
          <template #default="{ row }">
            <PercentText :bps="row.rateBps" />
          </template>
        </el-table-column>
        <el-table-column prop="commissionAmount" label="分润金额" width="130" align="right" sortable="custom">
          <template #default="{ row }">
            <MoneyText :cents="row.commissionAmount" />
          </template>
        </el-table-column>
        <el-table-column prop="reversedAmount" label="累计冲正金额" width="140" align="right" sortable="custom">
          <template #default="{ row }">
            <MoneyText :cents="row.reversedAmount" />
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="130" sortable="custom">
          <template #default="{ row }">
            <StatusBadge
              :tone="STATUS_TONE[row.status as CommissionStatus]"
              :label="COMMISSION_STATUS_LABELS[row.status as CommissionStatus] ?? row.status"
            />
          </template>
        </el-table-column>
        <el-table-column prop="settledAt" label="结算完成时间" width="180" sortable="custom">
          <template #default="{ row }">
            <span class="tabular-nums">{{ formatDateTime(row.settledAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="reversedAt" label="全额冲正时间" width="180" sortable="custom">
          <template #default="{ row }">
            <span class="tabular-nums">{{ formatDateTime(row.reversedAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="生成时间" width="180" sortable="custom">
          <template #default="{ row }">
            <span class="tabular-nums">{{ formatDateTime(row.createdAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="100" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openDetail(row.id)">查看详情</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty :description="emptyText" />
        </template>
      </el-table>

      <div class="table-pagination">
        <el-pagination
          layout="total, sizes, prev, pager, next"
          :current-page="pagination.current"
          :page-size="pagination.pageSize"
          :page-sizes="[10, 20, 50, 100]"
          :total="pagination.total"
          @current-change="handleCurrentChange"
          @size-change="handleSizeChange"
        />
      </div>
    </div>

    <CommissionRecordDetailDrawer v-model:open="detailOpen" :record-id="detailRecordId" />
  </div>
</template>

<style scoped>
.extra-filter {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.extra-filter-label {
  color: #6e6e73;
  font-size: 12px;
  font-weight: 500;
  line-height: 18px;
}

.extra-filter-input {
  width: 156px;
}

.extra-filter-select {
  width: 148px;
}

.page-alert {
  margin-bottom: 12px;
}

.id-stack,
.type-stack {
  display: flex;
  flex-direction: column;
  gap: 2px;
  line-height: 18px;
}

.secondary,
.depth-text {
  color: #86868b;
  font-size: 12px;
}

.table-pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}
</style>
