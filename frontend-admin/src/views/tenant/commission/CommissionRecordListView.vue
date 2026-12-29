<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { message } from 'ant-design-vue'
import {
  COMMISSION_RECORD_SORT_BY_OPTIONS,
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
  orderId: number | undefined
  beneficiaryDistributorId: number | undefined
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
  showSizeChanger: true,
  showTotal: (total: number) => `共 ${total} 条`,
})

const appliedQuery = ref<CommissionRecordQuery>({ ...DEFAULTS })
// 筛选栏当前草稿（未点「查询」前也实时同步），供导出使用
const draftFilter = ref<DocumentFilterQuery>({ ...DEFAULTS })
let requestSeq = 0

const detailOpen = ref(false)
const detailRecordId = ref<number | null>(null)

const columns = [
  { title: '明细 ID', dataIndex: 'id', key: 'id', width: 130 },
  { title: '关联分销订单 / 订单行', key: 'orderRef', width: 190 },
  { title: '受益分销商 ID', dataIndex: 'beneficiaryDistributorId', key: 'beneficiaryDistributorId', width: 140 },
  { title: '分润类型 / 层级', key: 'commissionType', width: 160 },
  { title: '分润基数', dataIndex: 'commissionableAmount', key: 'commissionableAmount', width: 130, align: 'right' },
  { title: '分润比例', dataIndex: 'rateBps', key: 'rateBps', width: 110, align: 'right' },
  { title: '分润金额', dataIndex: 'commissionAmount', key: 'commissionAmount', width: 130, align: 'right' },
  { title: '累计冲正金额', dataIndex: 'reversedAmount', key: 'reversedAmount', width: 140, align: 'right' },
  { title: '状态', dataIndex: 'status', key: 'status', width: 130 },
  { title: '结算完成时间', dataIndex: 'settledAt', key: 'settledAt', width: 180 },
  { title: '全额冲正时间', dataIndex: 'reversedAt', key: 'reversedAt', width: 180 },
  { title: '生成时间', dataIndex: 'createdAt', key: 'createdAt', width: 180 },
  { title: '操作', key: 'action', width: 100, fixed: 'right' },
]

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
    message.error(errorMessage.value)
  } finally {
    if (seq === requestSeq) {
      loading.value = false
    }
  }
}

function buildAppliedQuery(query: FilterQuery): CommissionRecordQuery {
  return {
    timeField: query.timeField,
    from: query.from,
    to: query.to,
    sortBy: query.sortBy,
    sortDir: query.sortDir,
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
  appliedQuery.value = { ...query }
  pagination.current = 1
  void fetchRecords()
}

function handleTableChange(page: { current?: number; pageSize?: number }) {
  pagination.current = page.current ?? 1
  pagination.pageSize = page.pageSize ?? pagination.pageSize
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
      :sort-by-options="COMMISSION_RECORD_SORT_BY_OPTIONS"
      :loading="loading"
      @search="handleSearch"
      @reset="handleReset"
      @draft-change="handleDraftChange"
    >
      <div class="extra-filter">
        <span class="extra-filter-label">订单 ID</span>
        <a-input-number
          v-model:value="filters.orderId"
          class="extra-filter-input"
          :min="1"
          :precision="0"
          :controls="false"
          placeholder="关联订单 ID"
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
        <span class="extra-filter-label">分润状态</span>
        <a-select
          v-model:value="filters.status"
          class="extra-filter-select"
          allow-clear
          placeholder="全部状态"
          :options="COMMISSION_STATUS_OPTIONS"
        />
      </div>
      <div class="extra-filter">
        <span class="extra-filter-label">分润类型</span>
        <a-select
          v-model:value="filters.commissionType"
          class="extra-filter-select"
          allow-clear
          placeholder="全部类型"
          :options="COMMISSION_TYPE_OPTIONS"
        />
      </div>
    </DocumentFilterBar>

    <div class="apple-card">
      <a-alert v-if="errorMessage" class="page-alert" type="error" show-icon :message="errorMessage" />
      <a-table
        class="apple-table"
        size="middle"
        :columns="columns"
        :data-source="records"
        :loading="loading"
        :pagination="pagination"
        :scroll="{ x: 1680 }"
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
          <template v-else-if="column.key === 'commissionType'">
            <div class="type-stack">
              <StatusBadge
                :tone="TYPE_TONE[record.commissionType as CommissionType]"
                :label="COMMISSION_TYPE_LABELS[record.commissionType as CommissionType] ?? record.commissionType"
              />
              <span class="depth-text tabular-nums">第 {{ record.depthLevel }} 层</span>
            </div>
          </template>
          <template v-else-if="column.key === 'commissionableAmount'">
            <MoneyText :cents="record.commissionableAmount" :colorize="false" />
          </template>
          <template v-else-if="column.key === 'rateBps'">
            <PercentText :bps="record.rateBps" />
          </template>
          <template v-else-if="column.key === 'commissionAmount'">
            <MoneyText :cents="record.commissionAmount" />
          </template>
          <template v-else-if="column.key === 'reversedAmount'">
            <MoneyText :cents="record.reversedAmount" />
          </template>
          <template v-else-if="column.key === 'status'">
            <StatusBadge
              :tone="STATUS_TONE[record.status as CommissionStatus]"
              :label="COMMISSION_STATUS_LABELS[record.status as CommissionStatus] ?? record.status"
            />
          </template>
          <template v-else-if="column.key === 'settledAt'">
            <span class="tabular-nums">{{ formatDateTime(record.settledAt) }}</span>
          </template>
          <template v-else-if="column.key === 'reversedAt'">
            <span class="tabular-nums">{{ formatDateTime(record.reversedAt) }}</span>
          </template>
          <template v-else-if="column.key === 'createdAt'">
            <span class="tabular-nums">{{ formatDateTime(record.createdAt) }}</span>
          </template>
          <template v-else-if="column.key === 'action'">
            <a-button type="link" size="small" @click="openDetail(record.id)">查看详情</a-button>
          </template>
          <template v-else>
            <span class="tabular-nums">{{ record[column.dataIndex as keyof CommissionRecordView] }}</span>
          </template>
        </template>
        <template #emptyText>
          <a-empty :description="emptyText" />
        </template>
      </a-table>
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
</style>
