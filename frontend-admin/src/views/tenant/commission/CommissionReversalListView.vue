<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { message } from 'ant-design-vue'
import {
  COMMISSION_REVERSAL_SORT_BY_OPTIONS,
  COMMISSION_REVERSAL_TIME_FIELD_OPTIONS,
  REVERSAL_SOURCE_STATUS_LABELS,
  REVERSAL_SOURCE_STATUS_OPTIONS,
  listCommissionReversals,
  type CommissionReversalQuery,
  type CommissionReversalView,
  type ReversalSourceStatus,
} from '@/api/commissionRecord'
import { ApiError } from '@/api/http'
import type { SortDir } from '@/api/types'
import DocumentFilterBar, { type DocumentFilterQuery } from '@/components/DocumentFilterBar.vue'
import ExportCsvButton from '@/components/ExportCsvButton.vue'
import MoneyText from '@/components/MoneyText.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import type { StatusBadgeTone } from '@/components/StatusBadge.vue'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import { formatLocalDateTime } from '@/utils/time'
import { hasPermission } from '@/utils/permission'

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
  orderId: number | undefined
  reverseOrderId: number | undefined
  beneficiaryDistributorId: number | undefined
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
  total: 0,
  showSizeChanger: true,
  showTotal: (total: number) => `共 ${total} 条`,
})

const appliedQuery = ref<CommissionReversalQuery>({ ...DEFAULTS })
// 筛选栏当前草稿（未点「查询」前也实时同步），供导出使用
const draftFilter = ref<DocumentFilterQuery>({ ...DEFAULTS })
let requestSeq = 0

const columns = [
  { title: '冲正流水 ID', dataIndex: 'id', key: 'id', width: 140 },
  { title: '逆向订单 ID', dataIndex: 'reverseOrderId', key: 'reverseOrderId', width: 130 },
  { title: '原订单 / 订单行', key: 'orderRef', width: 190 },
  { title: '原分润明细 ID', dataIndex: 'commissionRecordId', key: 'commissionRecordId', width: 140 },
  { title: '受益分销商 ID', dataIndex: 'beneficiaryDistributorId', key: 'beneficiaryDistributorId', width: 140 },
  { title: '冲正金额', dataIndex: 'reversalAmount', key: 'reversalAmount', width: 140, align: 'right' },
  { title: '冲正来源状态', dataIndex: 'sourceStatus', key: 'sourceStatus', width: 160 },
  { title: '冲正时间', dataIndex: 'createdAt', key: 'createdAt', width: 180 },
  { title: '更新时间', dataIndex: 'updatedAt', key: 'updatedAt', width: 180 },
]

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
    })
    if (seq !== requestSeq) return
    reversals.value = result.items
    pagination.total = result.total
  } catch (error) {
    if (seq !== requestSeq) return
    reversals.value = []
    pagination.total = 0
    errorMessage.value = error instanceof ApiError ? error.message : '加载分润冲正流水失败'
    message.error(errorMessage.value)
  } finally {
    if (seq === requestSeq) {
      loading.value = false
    }
  }
}

function buildAppliedQuery(query: FilterQuery): CommissionReversalQuery {
  return {
    timeField: query.timeField,
    from: query.from,
    to: query.to,
    sortBy: query.sortBy,
    sortDir: query.sortDir,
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
  appliedQuery.value = { ...query }
  pagination.current = 1
  void fetchReversals()
}

function handleTableChange(page: { current?: number; pageSize?: number }) {
  pagination.current = page.current ?? 1
  pagination.pageSize = page.pageSize ?? pagination.pageSize
  void fetchReversals()
}

void fetchReversals()
</script>

<template>
  <div class="commission-reversal-page">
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
      :sort-by-options="COMMISSION_REVERSAL_SORT_BY_OPTIONS"
      :loading="loading"
      @search="handleSearch"
      @reset="handleReset"
      @draft-change="handleDraftChange"
    >
      <div class="extra-filter">
        <span class="extra-filter-label">原订单 ID</span>
        <a-input-number
          v-model:value="filters.orderId"
          class="extra-filter-input"
          :min="1"
          :precision="0"
          :controls="false"
          placeholder="原订单 ID"
        />
      </div>
      <div class="extra-filter">
        <span class="extra-filter-label">逆向订单 ID</span>
        <a-input-number
          v-model:value="filters.reverseOrderId"
          class="extra-filter-input"
          :min="1"
          :precision="0"
          :controls="false"
          placeholder="逆向订单 ID"
        />
      </div>
      <div class="extra-filter">
        <span class="extra-filter-label">受益分销商 ID</span>
        <a-input-number
          v-model:value="filters.beneficiaryDistributorId"
          class="extra-filter-input"
          :min="1"
          :precision="0"
          :controls="false"
          placeholder="受益分销商 ID"
        />
      </div>
      <div class="extra-filter">
        <span class="extra-filter-label">冲正来源状态</span>
        <a-select
          v-model:value="filters.sourceStatus"
          class="extra-filter-select"
          allow-clear
          placeholder="全部状态"
          :options="REVERSAL_SOURCE_STATUS_OPTIONS"
        />
      </div>
    </DocumentFilterBar>

    <div class="apple-card">
      <a-alert v-if="errorMessage" class="page-alert" type="error" show-icon :message="errorMessage" />
      <a-table
        class="apple-table"
        size="middle"
        :columns="columns"
        :data-source="reversals"
        :loading="loading"
        :pagination="pagination"
        :scroll="{ x: 1400 }"
        row-key="id"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'orderRef'">
            <div class="id-stack tabular-nums">
              <span>订单 {{ record.orderId }}</span>
              <span class="secondary">订单行 {{ record.orderItemId }}</span>
            </div>
          </template>
          <template v-else-if="column.key === 'reversalAmount'">
            <MoneyText :cents="record.reversalAmount" />
          </template>
          <template v-else-if="column.key === 'sourceStatus'">
            <StatusBadge
              :tone="REVERSAL_TONE[record.sourceStatus as ReversalSourceStatus]"
              :label="REVERSAL_SOURCE_STATUS_LABELS[record.sourceStatus as ReversalSourceStatus] ?? record.sourceStatus"
            />
          </template>
          <template v-else-if="column.key === 'createdAt'">
            <span class="tabular-nums">{{ formatDateTime(record.createdAt) }}</span>
          </template>
          <template v-else-if="column.key === 'updatedAt'">
            <span class="tabular-nums">{{ formatDateTime(record.updatedAt) }}</span>
          </template>
          <template v-else>
            <span class="tabular-nums">{{ record[column.dataIndex as keyof CommissionReversalView] }}</span>
          </template>
        </template>
        <template #emptyText>
          <a-empty :description="emptyText" />
        </template>
      </a-table>
    </div>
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
  color: #86868b;
  font-size: 12px;
}
</style>
