<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, type TableInstance } from 'element-plus'
import { ApiError, type ExportQueryParams } from '@/api/http'
import {
  fetchTenantPayouts,
  type PayoutChannel,
  type PayoutListQuery,
  type PayoutOrderStatus,
  type PayoutOrderView,
} from '@/api/payout'
import DocumentFilterBar, { type DocumentFilterQuery, type FilterOption } from '@/components/DocumentFilterBar.vue'
import DocumentCountHint from '@/components/DocumentCountHint.vue'
import DocumentPager from '@/components/DocumentPager.vue'
import ExportCsvButton from '@/components/ExportCsvButton.vue'
import MoneyText from '@/components/MoneyText.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import type { SortDir } from '@/api/types'
import { buildDocumentExportParams } from '@/utils/documentExport'
import { createSummaryMethod } from '@/utils/tableSummary'
import { useTableSort } from '@/composables/useTableSort'
import WithdrawalDetailDrawer from './components/WithdrawalDetailDrawer.vue'
import type { EntityId } from '@/api/types'

interface PayoutFilterState {
  payoutNo: string
  withdrawalId: string
  payoutChannel: PayoutChannel | undefined
  status: PayoutOrderStatus | undefined
  channelTradeNo: string
}

const TIME_FIELD_OPTIONS: FilterOption[] = [
  { label: '发起时间', value: 'createdAt' },
  { label: '打款成功时间', value: 'paidAt' },
  { label: '打款失败时间', value: 'failedAt' },
]

const PAYOUT_CHANNEL_OPTIONS: { label: string; value: PayoutChannel }[] = [
  { label: '微信', value: 'WECHAT' },
  { label: '支付宝', value: 'ALIPAY' },
  { label: '银行卡', value: 'BANK' },
]

const PAYOUT_CHANNEL_LABELS: Record<PayoutChannel, string> = {
  WECHAT: '微信',
  ALIPAY: '支付宝',
  BANK: '银行卡',
}

const PAYOUT_STATUS_META: Record<
  PayoutOrderStatus,
  { label: string; tone: 'neutral' | 'warning' | 'success' | 'error' }
> = {
  INIT: { label: '初始化', tone: 'neutral' },
  PAYING: { label: '打款中', tone: 'warning' },
  PAID: { label: '已打款', tone: 'success' },
  PAY_FAILED: { label: '打款失败', tone: 'error' },
}

const PAYOUT_STATUS_OPTIONS = (
  Object.keys(PAYOUT_STATUS_META) as PayoutOrderStatus[]
).map((value) => ({ label: PAYOUT_STATUS_META[value].label, value }))

const loading = ref(false)
const withdrawalDrawerOpen = ref(false)
const selectedWithdrawalId = ref<EntityId | null>(null)
const items = ref<PayoutOrderView[]>([])
const count = ref<number | null>(null)
const countLoading = ref(false)
const pageNo = ref(1)
const pageSize = ref(20)
const hasNext = computed(() => items.value.length >= pageSize.value)
const summaryMethod = createSummaryMethod({ moneyProps: ['amount'] })
const appliedQuery = ref<PayoutListQuery>({
  timeField: 'createdAt',
  sortBy: 'createdAt',
  sortDir: 'DESC',
})
// 筛选栏当前草稿（未点「查询」前也实时同步），供导出使用
const draftFilter = ref<DocumentFilterQuery>({
  timeField: 'createdAt',
  from: undefined,
  to: undefined,
  sortBy: 'createdAt',
  sortDir: 'DESC',
})

const route = useRoute()

// 工作台卡片可携带 ?status=PAY_FAILED 直达筛选态
const initialStatus =
  typeof route.query.status === 'string' && Object.prototype.hasOwnProperty.call(PAYOUT_STATUS_META, route.query.status)
    ? (route.query.status as PayoutOrderStatus)
    : undefined

const filters = reactive<PayoutFilterState>({
  payoutNo: '',
  withdrawalId: '',
  payoutChannel: undefined,
  status: initialStatus,
  channelTradeNo: '',
})

function buildQuery(
  doc: { timeField: string; from?: string; to?: string; sortBy: string; sortDir: SortDir },
  page = pageNo.value,
  size = pageSize.value,
): PayoutListQuery | null {
  const rawWithdrawalId = filters.withdrawalId.trim()
  let withdrawalId: number | undefined
  if (rawWithdrawalId) {
    if (!/^\d+$/.test(rawWithdrawalId) || Number(rawWithdrawalId) <= 0) {
      ElMessage.warning('提现申请ID 需为正整数')
      return null
    }
    withdrawalId = Number(rawWithdrawalId)
  }
  const payoutNo = filters.payoutNo.trim()
  const channelTradeNo = filters.channelTradeNo.trim()
  return {
    timeField: doc.timeField,
    from: doc.from,
    to: doc.to,
    sortBy: doc.sortBy,
    sortDir: doc.sortDir,
    payoutNo: payoutNo || undefined,
    withdrawalId,
    payoutChannel: filters.payoutChannel || undefined,
    status: filters.status || undefined,
    channelTradeNo: channelTradeNo || undefined,
    pageNo: page,
    pageSize: size,
  }
}

let requestSeq = 0
const tableRef = ref<TableInstance>()

const { sortBy, sortDir, defaultSort, handleSortChange, resetSort } = useTableSort({
  defaultSortBy: 'createdAt',
  defaultSortDir: 'DESC',
  onChange: (nextSortBy, nextSortDir) => {
    appliedQuery.value = {
      ...appliedQuery.value,
      sortBy: nextSortBy,
      sortDir: nextSortDir,
      pageNo: 1,
      pageSize: pageSize.value,
    }
    draftFilter.value = { ...draftFilter.value, sortBy: nextSortBy, sortDir: nextSortDir }
    pageNo.value = 1
    void loadPayouts()
  },
})

async function loadPayouts() {
  const seq = ++requestSeq
  loading.value = true
  try {
    const result = await fetchTenantPayouts({ ...appliedQuery.value, withTotal: false })
    if (seq !== requestSeq) return
    items.value = result.items ?? []
    count.value = null
  } catch (error) {
    if (seq !== requestSeq) return
    ElMessage.error(error instanceof ApiError ? error.message : '打款执行单加载失败，请稍后重试')
    items.value = []
    count.value = null
  } finally {
    if (seq === requestSeq) {
      loading.value = false
    }
  }
}

function handleSearch(doc: { timeField: string; from?: string; to?: string; sortBy: string; sortDir: SortDir }) {
  const query = buildQuery(doc, 1, pageSize.value)
  if (!query) return
  appliedQuery.value = query
  pageNo.value = 1
  void loadPayouts()
}

function handleDraftChange(doc: DocumentFilterQuery) {
  draftFilter.value = doc
}

function handleReset(doc: { timeField: string; from?: string; to?: string; sortBy: string; sortDir: SortDir }) {
  filters.payoutNo = ''
  filters.withdrawalId = ''
  filters.payoutChannel = undefined
  filters.status = undefined
  filters.channelTradeNo = ''
  resetSort(tableRef.value)
  const next = { ...doc, sortBy: sortBy.value, sortDir: sortDir.value }
  draftFilter.value = {
    timeField: next.timeField,
    from: next.from,
    to: next.to,
    sortBy: next.sortBy,
    sortDir: next.sortDir,
  }
  const query = buildQuery(next, 1, pageSize.value)
  if (!query) return
  appliedQuery.value = query
  pageNo.value = 1
  void loadPayouts()
}

function handlePrevPage() {
  if (pageNo.value <= 1) return
  pageNo.value -= 1
  appliedQuery.value = { ...appliedQuery.value, pageNo: pageNo.value, pageSize: pageSize.value }
  void loadPayouts()
}

function handleNextPage() {
  if (!hasNext.value) return
  pageNo.value += 1
  appliedQuery.value = { ...appliedQuery.value, pageNo: pageNo.value, pageSize: pageSize.value }
  void loadPayouts()
}

function handleSizeChange(size: number) {
  pageSize.value = size
  pageNo.value = 1
  appliedQuery.value = { ...appliedQuery.value, pageNo: 1, pageSize: size }
  void loadPayouts()
}

function handleJumpPage(page: number) {
  pageNo.value = page
  appliedQuery.value = { ...appliedQuery.value, pageNo: page, pageSize: pageSize.value }
  void loadPayouts()
}

async function loadCount() {
  if (countLoading.value) return
  countLoading.value = true
  try {
    const result = await fetchTenantPayouts({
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

const exportParams = computed<ExportQueryParams>(() => {
  const query = draftFilter.value
  const withdrawalText = filters.withdrawalId.trim()
  const payoutNo = filters.payoutNo.trim()
  const channelTradeNo = filters.channelTradeNo.trim()
  return buildDocumentExportParams(query, {
    payoutNo: payoutNo || undefined,
    // 非法值原样交给后端校验拒绝，避免静默放宽筛选范围
    withdrawalId: withdrawalText ? (/^[1-9]\d*$/.test(withdrawalText) ? Number(withdrawalText) : withdrawalText) : undefined,
    payoutChannel: filters.payoutChannel || undefined,
    status: filters.status || undefined,
    channelTradeNo: channelTradeNo || undefined,
  })
})

function channelLabel(channel: PayoutChannel): string {
  return PAYOUT_CHANNEL_LABELS[channel] ?? channel
}

function statusMeta(status: PayoutOrderStatus) {
  return PAYOUT_STATUS_META[status] ?? { label: status, tone: 'neutral' as const }
}

function formatDateTime(value?: string | null): string {
  if (!value) return '-'
  return value.replace('T', ' ').slice(0, 19)
}

function openWithdrawalDetail(withdrawalId: EntityId) {
  selectedWithdrawalId.value = withdrawalId
  withdrawalDrawerOpen.value = true
}

onMounted(() => {
  const initial = buildQuery(
    { timeField: 'createdAt', sortBy: 'createdAt', sortDir: 'DESC' },
    1,
    pageSize.value,
  )
  if (!initial) return
  appliedQuery.value = initial
  void loadPayouts()
})
</script>

<template>
  <div class="payout-list-view document-page">
    <PageHeader title="打款执行单" subtitle="查看提现申请对应的每次打款执行尝试、通道流水与时间节点">
      <template #extra>
        <ExportCsvButton url="/settlement/payouts/export" :params="exportParams" />
      </template>
    </PageHeader>

    <DocumentFilterBar
      :time-field-options="TIME_FIELD_OPTIONS"
      :sort-by="sortBy"
      :sort-dir="sortDir"
      :loading="loading"
      @search="handleSearch"
      @reset="handleReset"
      @draft-change="handleDraftChange"
    >
      <div class="filter-item">
        <span class="filter-label">打款单号</span>
        <el-input v-model="filters.payoutNo" class="filter-control" placeholder="打款单号" clearable />
      </div>
      <div class="filter-item">
        <span class="filter-label">提现申请ID</span>
        <el-input
          v-model="filters.withdrawalId"
          class="filter-control filter-control-sm"
          placeholder="提现申请ID"
          clearable
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">打款渠道</span>
        <el-select
          v-model="filters.payoutChannel"
          class="filter-control filter-control-sm"
          placeholder="全部"
          clearable
        >
          <el-option
            v-for="item in PAYOUT_CHANNEL_OPTIONS"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
      </div>
      <div class="filter-item">
        <span class="filter-label">状态</span>
        <el-select
          v-model="filters.status"
          class="filter-control filter-control-sm"
          placeholder="全部"
          clearable
        >
          <el-option
            v-for="item in PAYOUT_STATUS_OPTIONS"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
      </div>
      <div class="filter-item">
        <span class="filter-label">渠道流水号</span>
        <el-input
          v-model="filters.channelTradeNo"
          class="filter-control"
          placeholder="渠道流水号"
          clearable
        />
      </div>
    </DocumentFilterBar>

    <div class="apple-card table-card">
      <el-table
        ref="tableRef"
        class="apple-table"
        row-key="id"
        :data="items"
        v-loading="loading"
        :default-sort="defaultSort"
        style="width: 100%"
        show-summary
        :summary-method="summaryMethod"
        @sort-change="handleSortChange"
      >
        <el-table-column prop="payoutNo" label="打款单号" width="180" fixed="left" sortable="custom">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.payoutNo }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="withdrawalId" label="关联提现申请ID" width="132" sortable="custom">
          <template #default="{ row }">
            <el-button link type="primary" size="small" class="id-link" @click="openWithdrawalDetail(row.withdrawalId)">
              #{{ row.withdrawalId }}
            </el-button>
          </template>
        </el-table-column>
        <el-table-column prop="attemptNo" label="尝试次数" width="92" sortable="custom">
          <template #default="{ row }">
            <span>第 {{ row.attemptNo }} 次</span>
          </template>
        </el-table-column>
        <el-table-column prop="payoutChannel" label="打款渠道" width="96" sortable="custom">
          <template #default="{ row }">
            <span>{{ channelLabel(row.payoutChannel) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="amount" label="打款金额" width="120" align="right" sortable="custom">
          <template #default="{ row }">
            <MoneyText :cents="row.amount" :colorize="false" />
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="100" sortable="custom">
          <template #default="{ row }">
            <StatusBadge :tone="statusMeta(row.status).tone" :label="statusMeta(row.status).label" />
          </template>
        </el-table-column>
        <el-table-column prop="channelTradeNo" label="渠道流水号" width="180" sortable="custom">
          <template #default="{ row }">
            <span v-if="row.channelTradeNo" class="tabular-nums">{{ row.channelTradeNo }}</span>
            <span v-else class="empty-text">-</span>
          </template>
        </el-table-column>
        <el-table-column prop="failMessage" label="失败原因" width="220" show-overflow-tooltip sortable="custom">
          <template #default="{ row }">
            <div v-if="row.failCode || row.failMessage" class="fail-reason">
              <span v-if="row.failCode" class="fail-code tabular-nums">{{ row.failCode }}</span>
              <span v-if="row.failMessage" class="fail-message" :title="row.failMessage">
                {{ row.failMessage }}
              </span>
            </div>
            <span v-else class="empty-text">-</span>
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="发起时间" width="170" sortable="custom">
          <template #default="{ row }">
            <span class="tabular-nums">{{ formatDateTime(row.createdAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="paidAt" label="打款成功时间" width="170" sortable="custom">
          <template #default="{ row }">
            <span class="tabular-nums">{{ formatDateTime(row.paidAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="failedAt" label="打款失败时间" width="170" sortable="custom">
          <template #default="{ row }">
            <span class="tabular-nums">{{ formatDateTime(row.failedAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="nextQueryAt" label="下次查单时间" width="170" sortable="custom">
          <template #default="{ row }">
            <span class="tabular-nums">{{ formatDateTime(row.nextQueryAt) }}</span>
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
    </div>

    <WithdrawalDetailDrawer
      v-model:open="withdrawalDrawerOpen"
      :withdrawal-id="selectedWithdrawalId"
      @changed="loadPayouts"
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
  width: 168px;
}

.filter-control-sm {
  width: 132px;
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

.empty-text {
  color: var(--apple-text-tertiary);
}

.fail-reason {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 6px;
  min-width: 0;
}

.fail-code {
  flex-shrink: 0;
  padding: 0 5px;
  color: var(--apple-error-text);
  font-size: 11px;
  line-height: 18px;
  background: rgba(255, 59, 48, 0.1);
  border-radius: 4px;
}

.fail-message {
  overflow: hidden;
  color: var(--apple-text-secondary);
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
