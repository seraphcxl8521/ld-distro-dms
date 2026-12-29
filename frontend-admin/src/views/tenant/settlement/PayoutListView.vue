<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { message } from 'ant-design-vue'
import { ApiError, type ExportQueryParams } from '@/api/http'
import {
  fetchTenantPayouts,
  type PayoutChannel,
  type PayoutListQuery,
  type PayoutOrderStatus,
  type PayoutOrderView,
} from '@/api/payout'
import DocumentFilterBar, { type DocumentFilterQuery, type FilterOption } from '@/components/DocumentFilterBar.vue'
import ExportCsvButton from '@/components/ExportCsvButton.vue'
import MoneyText from '@/components/MoneyText.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import type { SortDir } from '@/api/types'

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

const SORT_BY_OPTIONS: FilterOption[] = [
  ...TIME_FIELD_OPTIONS,
  { label: '打款金额', value: 'amount' },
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

const columns = [
  { title: '打款单号', dataIndex: 'payoutNo', key: 'payoutNo', width: 180, fixed: 'left' as const },
  { title: '关联提现申请ID', dataIndex: 'withdrawalId', key: 'withdrawalId', width: 132 },
  { title: '尝试次数', dataIndex: 'attemptNo', key: 'attemptNo', width: 92 },
  { title: '打款渠道', dataIndex: 'payoutChannel', key: 'payoutChannel', width: 96 },
  { title: '打款金额', dataIndex: 'amount', key: 'amount', width: 120, align: 'right' as const },
  { title: '状态', dataIndex: 'status', key: 'status', width: 100 },
  { title: '渠道流水号', dataIndex: 'channelTradeNo', key: 'channelTradeNo', width: 180 },
  { title: '失败原因', dataIndex: 'failMessage', key: 'failMessage', width: 220, ellipsis: true },
  { title: '发起时间', dataIndex: 'createdAt', key: 'createdAt', width: 170 },
  { title: '打款成功时间', dataIndex: 'paidAt', key: 'paidAt', width: 170 },
  { title: '打款失败时间', dataIndex: 'failedAt', key: 'failedAt', width: 170 },
  { title: '下次查单时间', dataIndex: 'nextQueryAt', key: 'nextQueryAt', width: 170 },
]

const loading = ref(false)
const items = ref<PayoutOrderView[]>([])
const total = ref(0)
const pageNo = ref(1)
const pageSize = ref(20)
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
      message.warning('提现申请ID 需为正整数')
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

async function loadPayouts() {
  const seq = ++requestSeq
  loading.value = true
  try {
    const result = await fetchTenantPayouts(appliedQuery.value)
    if (seq !== requestSeq) return
    items.value = result.items ?? []
    total.value = result.total ?? 0
  } catch (error) {
    if (seq !== requestSeq) return
    message.error(error instanceof ApiError ? error.message : '打款执行单加载失败，请稍后重试')
    items.value = []
    total.value = 0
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
  const query = buildQuery(doc, 1, pageSize.value)
  if (!query) return
  appliedQuery.value = query
  pageNo.value = 1
  void loadPayouts()
}

function handleTableChange(pager: { current?: number; pageSize?: number }) {
  const nextPageSize = pager.pageSize ?? pageSize.value
  if (nextPageSize !== pageSize.value) {
    pageSize.value = nextPageSize
    pageNo.value = 1
  } else {
    pageNo.value = pager.current ?? 1
  }
  appliedQuery.value = { ...appliedQuery.value, pageNo: pageNo.value, pageSize: pageSize.value }
  void loadPayouts()
}

const pagination = computed(() => ({
  current: pageNo.value,
  pageSize: pageSize.value,
  total: total.value,
  showSizeChanger: true,
  pageSizeOptions: ['10', '20', '50', '100'],
  showTotal: (value: number) => `共 ${value} 条`,
}))

const exportParams = computed<ExportQueryParams>(() => {
  const query = draftFilter.value
  const withdrawalText = filters.withdrawalId.trim()
  const payoutNo = filters.payoutNo.trim()
  const channelTradeNo = filters.channelTradeNo.trim()
  return {
    payoutNo: payoutNo || undefined,
    // 非法值原样交给后端校验拒绝，避免静默放宽筛选范围
    withdrawalId: withdrawalText ? (/^[1-9]\d*$/.test(withdrawalText) ? Number(withdrawalText) : withdrawalText) : undefined,
    payoutChannel: filters.payoutChannel || undefined,
    status: filters.status || undefined,
    channelTradeNo: channelTradeNo || undefined,
    timeField: query.timeField,
    from: query.from,
    to: query.to,
    sortBy: query.sortBy,
    sortDir: query.sortDir,
  }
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
  <div class="payout-list-view">
    <PageHeader title="打款执行单" subtitle="查看提现申请对应的每次打款执行尝试、通道流水与时间节点">
      <template #extra>
        <ExportCsvButton url="/settlement/payouts/export" :params="exportParams" />
      </template>
    </PageHeader>

    <DocumentFilterBar
      :time-field-options="TIME_FIELD_OPTIONS"
      :sort-by-options="SORT_BY_OPTIONS"
      :loading="loading"
      @search="handleSearch"
      @reset="handleReset"
      @draft-change="handleDraftChange"
    >
      <div class="filter-item">
        <span class="filter-label">打款单号</span>
        <a-input v-model:value="filters.payoutNo" class="filter-control" placeholder="打款单号" allow-clear />
      </div>
      <div class="filter-item">
        <span class="filter-label">提现申请ID</span>
        <a-input
          v-model:value="filters.withdrawalId"
          class="filter-control filter-control-sm"
          placeholder="提现申请ID"
          allow-clear
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">打款渠道</span>
        <a-select
          v-model:value="filters.payoutChannel"
          class="filter-control filter-control-sm"
          placeholder="全部"
          allow-clear
          :options="PAYOUT_CHANNEL_OPTIONS"
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">状态</span>
        <a-select
          v-model:value="filters.status"
          class="filter-control filter-control-sm"
          placeholder="全部"
          allow-clear
          :options="PAYOUT_STATUS_OPTIONS"
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">渠道流水号</span>
        <a-input
          v-model:value="filters.channelTradeNo"
          class="filter-control"
          placeholder="渠道流水号"
          allow-clear
        />
      </div>
    </DocumentFilterBar>

    <div class="apple-card table-card">
      <a-table
        class="apple-table"
        row-key="id"
        :loading="loading"
        :columns="columns"
        :data-source="items"
        :pagination="pagination"
        :scroll="{ x: 1680 }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'payoutNo'">
            <span class="tabular-nums">{{ record.payoutNo }}</span>
          </template>
          <template v-else-if="column.key === 'withdrawalId'">
            <span class="tabular-nums">#{{ record.withdrawalId }}</span>
          </template>
          <template v-else-if="column.key === 'attemptNo'">
            <span>第 {{ record.attemptNo }} 次</span>
          </template>
          <template v-else-if="column.key === 'payoutChannel'">
            <span>{{ channelLabel(record.payoutChannel) }}</span>
          </template>
          <template v-else-if="column.key === 'amount'">
            <MoneyText :cents="record.amount" :colorize="false" />
          </template>
          <template v-else-if="column.key === 'status'">
            <StatusBadge :tone="statusMeta(record.status).tone" :label="statusMeta(record.status).label" />
          </template>
          <template v-else-if="column.key === 'channelTradeNo'">
            <span v-if="record.channelTradeNo" class="tabular-nums">{{ record.channelTradeNo }}</span>
            <span v-else class="empty-text">-</span>
          </template>
          <template v-else-if="column.key === 'failMessage'">
            <div v-if="record.failCode || record.failMessage" class="fail-reason">
              <span v-if="record.failCode" class="fail-code tabular-nums">{{ record.failCode }}</span>
              <span v-if="record.failMessage" class="fail-message" :title="record.failMessage">
                {{ record.failMessage }}
              </span>
            </div>
            <span v-else class="empty-text">-</span>
          </template>
          <template v-else-if="column.key === 'createdAt'">
            <span class="tabular-nums">{{ formatDateTime(record.createdAt) }}</span>
          </template>
          <template v-else-if="column.key === 'paidAt'">
            <span class="tabular-nums">{{ formatDateTime(record.paidAt) }}</span>
          </template>
          <template v-else-if="column.key === 'failedAt'">
            <span class="tabular-nums">{{ formatDateTime(record.failedAt) }}</span>
          </template>
          <template v-else-if="column.key === 'nextQueryAt'">
            <span class="tabular-nums">{{ formatDateTime(record.nextQueryAt) }}</span>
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
  width: 168px;
}

.filter-control-sm {
  width: 132px;
}

.table-card {
  padding: 12px 16px 16px;
}

.empty-text {
  color: #86868b;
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
  color: #d70015;
  font-size: 11px;
  line-height: 18px;
  background: rgba(255, 59, 48, 0.1);
  border-radius: 4px;
}

.fail-message {
  overflow: hidden;
  color: #6e6e73;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
