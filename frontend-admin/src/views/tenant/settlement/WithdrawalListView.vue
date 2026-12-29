<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { message, type TableColumnsType, type TablePaginationConfig } from 'ant-design-vue'
import DocumentFilterBar, {
  type DocumentFilterQuery,
  type FilterOption,
} from '@/components/DocumentFilterBar.vue'
import ExportCsvButton from '@/components/ExportCsvButton.vue'
import MoneyText from '@/components/MoneyText.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { ApiError, type ExportQueryParams } from '@/api/http'
import {
  listWithdrawals,
  formatDateTime,
  PAYOUT_CHANNEL_LABELS,
  WITHDRAWAL_STATUS_META,
  type PayoutChannel,
  type WithdrawalListQuery,
  type WithdrawalStatus,
  type WithdrawalSummaryView,
} from '@/api/withdrawal'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import { hasPermission } from '@/utils/permission'
import WithdrawalDetailDrawer from './components/WithdrawalDetailDrawer.vue'
import type { EntityId } from '@/api/types'

interface DraftFilters {
  distributorId: string
  withdrawNo: string
  status: WithdrawalStatus | undefined
  payoutChannel: PayoutChannel | undefined
}

interface AppliedQuery extends DocumentFilterQuery {
  distributorId?: number
  withdrawNo?: string
  status?: WithdrawalStatus
  payoutChannel?: PayoutChannel
}

const timeFieldOptions: FilterOption[] = [
  { label: '申请时间', value: 'createdAt' },
  { label: '审核时间', value: 'reviewedAt' },
  { label: '打款时间', value: 'paidAt' },
  { label: '终止时间', value: 'terminatedAt' },
]

const sortByOptions: FilterOption[] = [
  { label: '申请时间', value: 'createdAt' },
  { label: '审核时间', value: 'reviewedAt' },
  { label: '打款时间', value: 'paidAt' },
  { label: '终止时间', value: 'terminatedAt' },
  { label: '申请金额', value: 'applyAmount' },
  { label: '实到金额', value: 'actualAmount' },
]

const statusOptions = (Object.keys(WITHDRAWAL_STATUS_META) as WithdrawalStatus[]).map((value) => ({
  value,
  label: WITHDRAWAL_STATUS_META[value].label,
}))

const channelOptions = (Object.keys(PAYOUT_CHANNEL_LABELS) as PayoutChannel[]).map((value) => ({
  value,
  label: PAYOUT_CHANNEL_LABELS[value],
}))

const columns: TableColumnsType<WithdrawalSummaryView> = [
  { title: '提现单号', dataIndex: 'withdrawNo', key: 'withdrawNo', width: 180, fixed: 'left' },
  { title: '分销商 ID', dataIndex: 'distributorId', key: 'distributorId', width: 110 },
  { title: '申请金额', dataIndex: 'applyAmount', key: 'applyAmount', width: 130, align: 'right' },
  { title: '手续费', dataIndex: 'feeAmount', key: 'feeAmount', width: 110, align: 'right' },
  { title: '实到金额', dataIndex: 'actualAmount', key: 'actualAmount', width: 130, align: 'right' },
  { title: '打款渠道', dataIndex: 'payoutChannel', key: 'payoutChannel', width: 100 },
  { title: '收款信息（脱敏）', dataIndex: 'payeeInfoMasked', key: 'payeeInfoMasked', width: 220, ellipsis: true },
  { title: '状态', dataIndex: 'status', key: 'status', width: 100 },
  { title: '申请时间', dataIndex: 'createdAt', key: 'createdAt', width: 170 },
  { title: '审核时间', dataIndex: 'reviewedAt', key: 'reviewedAt', width: 170 },
  { title: '打款时间', dataIndex: 'paidAt', key: 'paidAt', width: 170 },
  { title: '操作', key: 'action', width: 90, fixed: 'right' },
]

const route = useRoute()
const tenantAuth = useTenantAuthStore()
const canExport = computed(() => hasPermission(tenantAuth.permissions, ['settlement:read', 'export:execute']))

// 工作台卡片可携带 ?status=PENDING_REVIEW 直达筛选态
const initialStatus =
  typeof route.query.status === 'string' && Object.prototype.hasOwnProperty.call(WITHDRAWAL_STATUS_META, route.query.status)
    ? (route.query.status as WithdrawalStatus)
    : undefined

const draft = reactive<DraftFilters>({
  distributorId: '',
  withdrawNo: '',
  status: initialStatus,
  payoutChannel: undefined,
})

const applied = ref<AppliedQuery>({
  timeField: 'createdAt',
  from: undefined,
  to: undefined,
  sortBy: 'createdAt',
  sortDir: 'DESC',
  status: initialStatus,
})
// 筛选栏当前草稿（未点「查询」前也实时同步），供导出使用
const draftFilter = ref<DocumentFilterQuery>({
  timeField: 'createdAt',
  from: undefined,
  to: undefined,
  sortBy: 'createdAt',
  sortDir: 'DESC',
})

const pageNo = ref(1)
const pageSize = ref(20)
const total = ref(0)
const items = ref<WithdrawalSummaryView[]>([])
const loading = ref(false)

const drawerOpen = ref(false)
const selectedId = ref<EntityId | null>(null)

let listSeq = 0

const pagination = computed<TablePaginationConfig>(() => ({
  current: pageNo.value,
  pageSize: pageSize.value,
  total: total.value,
  showSizeChanger: true,
  showQuickJumper: true,
  pageSizeOptions: ['10', '20', '50', '100'],
  showTotal: (count: number) => `共 ${count} 条`,
}))

const hasAppliedCondition = computed(() => {
  const query = applied.value
  return Boolean(
    query.distributorId !== undefined ||
      query.withdrawNo ||
      query.status ||
      query.payoutChannel ||
      query.from ||
      query.to,
  )
})

const exportParams = computed<ExportQueryParams>(() => {
  const query = draftFilter.value
  const distributorText = draft.distributorId.trim()
  const withdrawNo = draft.withdrawNo.trim()
  return {
    timeField: query.timeField,
    from: query.from,
    to: query.to,
    sortBy: query.sortBy,
    sortDir: query.sortDir,
    // 非法值原样交给后端校验拒绝，避免静默放宽筛选范围
    distributorId: distributorText ? (/^[1-9]\d*$/.test(distributorText) ? Number(distributorText) : distributorText) : undefined,
    withdrawNo: withdrawNo || undefined,
    status: draft.status,
    payoutChannel: draft.payoutChannel,
  }
})

function notifyError(error: unknown, fallback: string) {
  // 普通 403 已由 HTTP 拦截器统一提示
  if (error instanceof ApiError && error.httpStatus === 403) return
  message.error(error instanceof ApiError && error.message ? error.message : fallback)
}

function buildListParams(): WithdrawalListQuery {
  const query = applied.value
  return {
    timeField: query.timeField,
    from: query.from,
    to: query.to,
    sortBy: query.sortBy,
    sortDir: query.sortDir,
    distributorId: query.distributorId,
    withdrawNo: query.withdrawNo,
    status: query.status,
    payoutChannel: query.payoutChannel,
    pageNo: pageNo.value,
    pageSize: pageSize.value,
  }
}

async function loadList() {
  const seq = ++listSeq
  loading.value = true
  try {
    const result = await listWithdrawals(buildListParams())
    if (seq !== listSeq) return
    items.value = result.items ?? []
    total.value = result.total ?? 0
  } catch (error) {
    if (seq !== listSeq) return
    items.value = []
    total.value = 0
    notifyError(error, '加载提现申请失败')
  } finally {
    if (seq === listSeq) loading.value = false
  }
}

function snapshotQuery(query: DocumentFilterQuery): AppliedQuery | null {
  const distributorText = draft.distributorId.trim()
  if (distributorText && !/^[1-9]\d*$/.test(distributorText)) {
    message.warning('分销商 ID 必须为正整数')
    return null
  }
  const withdrawNo = draft.withdrawNo.trim()
  return {
    ...query,
    distributorId: distributorText ? Number(distributorText) : undefined,
    withdrawNo: withdrawNo || undefined,
    status: draft.status,
    payoutChannel: draft.payoutChannel,
  }
}

function handleSearch(query: DocumentFilterQuery) {
  const next = snapshotQuery(query)
  if (!next) return
  applied.value = next
  pageNo.value = 1
  void loadList()
}

function handleDraftChange(query: DocumentFilterQuery) {
  draftFilter.value = query
}

function handleReset(query: DocumentFilterQuery) {
  draft.distributorId = ''
  draft.withdrawNo = ''
  draft.status = undefined
  draft.payoutChannel = undefined
  applied.value = { ...query }
  pageNo.value = 1
  void loadList()
}

function handleTableChange(next: TablePaginationConfig) {
  pageNo.value = next.current ?? 1
  pageSize.value = next.pageSize ?? pageSize.value
  void loadList()
}

function openDetail(record: WithdrawalSummaryView) {
  selectedId.value = record.id
  drawerOpen.value = true
}

onMounted(() => {
  void loadList()
})
</script>

<template>
  <div class="withdrawal-list-page">
    <PageHeader title="提现申请" subtitle="审核分销商提现申请，审批通过触发打款，支持拒绝、终止、原单重试与受控导出">
      <template #extra>
        <ExportCsvButton
          v-if="canExport"
          url="/settlement/withdrawals/export"
          :params="exportParams"
          channel="tenant"
        />
      </template>
    </PageHeader>

    <DocumentFilterBar
      :time-field-options="timeFieldOptions"
      :sort-by-options="sortByOptions"
      default-time-field="createdAt"
      default-sort-by="createdAt"
      :loading="loading"
      @search="handleSearch"
      @reset="handleReset"
      @draft-change="handleDraftChange"
    >
      <div class="filter-field">
        <span class="filter-caption">提现单号</span>
        <a-input
          v-model:value="draft.withdrawNo"
          class="filter-control"
          placeholder="提现单号"
          allow-clear
        />
      </div>
      <div class="filter-field">
        <span class="filter-caption">分销商 ID</span>
        <a-input
          v-model:value="draft.distributorId"
          class="filter-control filter-control--short"
          placeholder="分销商 ID"
          allow-clear
          inputmode="numeric"
        />
      </div>
      <div class="filter-field">
        <span class="filter-caption">状态</span>
        <a-select
          v-model:value="draft.status"
          class="filter-control"
          placeholder="全部状态"
          :options="statusOptions"
          allow-clear
        />
      </div>
      <div class="filter-field">
        <span class="filter-caption">打款渠道</span>
        <a-select
          v-model:value="draft.payoutChannel"
          class="filter-control filter-control--short"
          placeholder="全部渠道"
          :options="channelOptions"
          allow-clear
        />
      </div>
    </DocumentFilterBar>

    <div class="apple-card table-card">
      <a-table
        row-key="id"
        class="apple-table"
        size="middle"
        :columns="columns"
        :data-source="items"
        :loading="loading"
        :pagination="pagination"
        :scroll="{ x: 1500 }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'withdrawNo'">
            <span class="tabular-nums">{{ record.withdrawNo }}</span>
          </template>
          <template v-else-if="column.key === 'distributorId'">
            <span class="tabular-nums">{{ record.distributorId }}</span>
          </template>
          <template v-else-if="column.key === 'applyAmount'">
            <MoneyText :cents="record.applyAmount" :colorize="false" />
          </template>
          <template v-else-if="column.key === 'feeAmount'">
            <MoneyText :cents="record.feeAmount" :colorize="false" />
          </template>
          <template v-else-if="column.key === 'actualAmount'">
            <MoneyText :cents="record.actualAmount" :colorize="false" />
          </template>
          <template v-else-if="column.key === 'payoutChannel'">
            {{ PAYOUT_CHANNEL_LABELS[record.payoutChannel as PayoutChannel] ?? record.payoutChannel }}
          </template>
          <template v-else-if="column.key === 'payeeInfoMasked'">
            {{ record.payeeInfoMasked || '-' }}
          </template>
          <template v-else-if="column.key === 'status'">
            <StatusBadge
              :tone="WITHDRAWAL_STATUS_META[record.status as WithdrawalStatus]?.tone ?? 'neutral'"
              :label="WITHDRAWAL_STATUS_META[record.status as WithdrawalStatus]?.label ?? record.status"
            />
          </template>
          <template v-else-if="column.key === 'createdAt'">
            <span class="tabular-nums">{{ formatDateTime(record.createdAt) }}</span>
          </template>
          <template v-else-if="column.key === 'reviewedAt'">
            <span class="tabular-nums">{{ formatDateTime(record.reviewedAt) }}</span>
          </template>
          <template v-else-if="column.key === 'paidAt'">
            <span class="tabular-nums">{{ formatDateTime(record.paidAt) }}</span>
          </template>
          <template v-else-if="column.key === 'action'">
            <a-button type="link" size="small" @click="openDetail(record as WithdrawalSummaryView)">详情</a-button>
          </template>
        </template>

        <template #emptyText>
          <a-empty :description="hasAppliedCondition ? '当前筛选条件下无匹配记录' : '暂无提现申请'" />
        </template>
      </a-table>
    </div>

    <WithdrawalDetailDrawer v-model:open="drawerOpen" :withdrawal-id="selectedId" @changed="loadList" />
  </div>
</template>

<style scoped>
.filter-field {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.filter-caption {
  color: var(--apple-text-secondary);
  font-size: 12px;
  font-weight: 500;
  line-height: 18px;
}

.filter-control {
  width: 168px;
}

.filter-control--short {
  width: 132px;
}

.table-card {
  padding: 0;
  overflow: hidden;
}
</style>
