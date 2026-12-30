<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, type TableInstance } from 'element-plus'
import DocumentFilterBar, {
  type DocumentFilterQuery,
  type FilterOption,
} from '@/components/DocumentFilterBar.vue'
import DocumentCountHint from '@/components/DocumentCountHint.vue'
import DocumentPager from '@/components/DocumentPager.vue'
import ExportCsvButton from '@/components/ExportCsvButton.vue'
import MoneyText from '@/components/MoneyText.vue'
import PageHeader from '@/components/PageHeader.vue'
import PiiPlaintextButton from '@/components/PiiPlaintextButton.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { ApiError, type ExportQueryParams } from '@/api/http'
import {
  listWithdrawals,
  formatDateTime,
  getPayeePlaintext,
  PAYOUT_CHANNEL_LABELS,
  WITHDRAWAL_STATUS_META,
  type PayoutChannel,
  type WithdrawalListQuery,
  type WithdrawalStatus,
  type WithdrawalSummaryView,
} from '@/api/withdrawal'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import { hasPermission } from '@/utils/permission'
import { buildDocumentExportParams } from '@/utils/documentExport'
import { formatPayeePlaintext } from '@/utils/payee'
import { createSummaryMethod } from '@/utils/tableSummary'
import { useTableSort } from '@/composables/useTableSort'
import WithdrawalDetailDrawer from './components/WithdrawalDetailDrawer.vue'
import DistributorDetailDrawer from '../distributor/components/DistributorDetailDrawer.vue'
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

const statusOptions = (Object.keys(WITHDRAWAL_STATUS_META) as WithdrawalStatus[]).map((value) => ({
  value,
  label: WITHDRAWAL_STATUS_META[value].label,
}))

const channelOptions = (Object.keys(PAYOUT_CHANNEL_LABELS) as PayoutChannel[]).map((value) => ({
  value,
  label: PAYOUT_CHANNEL_LABELS[value],
}))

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
const count = ref<number | null>(null)
const countLoading = ref(false)
const items = ref<WithdrawalSummaryView[]>([])
const loading = ref(false)
const hasNext = computed(() => items.value.length >= pageSize.value)
const summaryMethod = createSummaryMethod({
  moneyProps: ['applyAmount', 'feeAmount', 'actualAmount'],
})

const drawerOpen = ref(false)
const selectedId = ref<EntityId | null>(null)
const distributorDrawerOpen = ref(false)
const selectedDistributorId = ref<EntityId | null>(null)

let listSeq = 0
const tableRef = ref<TableInstance>()

const { sortBy, sortDir, defaultSort, handleSortChange, resetSort } = useTableSort({
  defaultSortBy: 'createdAt',
  defaultSortDir: 'DESC',
  onChange: (nextSortBy, nextSortDir) => {
    applied.value = { ...applied.value, sortBy: nextSortBy, sortDir: nextSortDir }
    draftFilter.value = { ...draftFilter.value, sortBy: nextSortBy, sortDir: nextSortDir }
    pageNo.value = 1
    void loadList()
  },
})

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
  return buildDocumentExportParams(query, {
    // 非法值原样交给后端校验拒绝，避免静默放宽筛选范围
    distributorId: distributorText ? (/^[1-9]\d*$/.test(distributorText) ? Number(distributorText) : distributorText) : undefined,
    withdrawNo: withdrawNo || undefined,
    status: draft.status,
    payoutChannel: draft.payoutChannel,
  })
})

function notifyError(error: unknown, fallback: string) {
  // 普通 403 已由 HTTP 拦截器统一提示
  if (error instanceof ApiError && error.httpStatus === 403) return
  ElMessage.error(error instanceof ApiError && error.message ? error.message : fallback)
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
    const result = await listWithdrawals({ ...buildListParams(), withTotal: false })
    if (seq !== listSeq) return
    items.value = result.items ?? []
    count.value = null
  } catch (error) {
    if (seq !== listSeq) return
    items.value = []
    count.value = null
    notifyError(error, '加载提现申请失败')
  } finally {
    if (seq === listSeq) loading.value = false
  }
}

function snapshotQuery(query: DocumentFilterQuery): AppliedQuery | null {
  const distributorText = draft.distributorId.trim()
  if (distributorText && !/^[1-9]\d*$/.test(distributorText)) {
    ElMessage.warning('分销商 ID 必须为正整数')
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
  resetSort(tableRef.value)
  const next = { ...query, sortBy: sortBy.value, sortDir: sortDir.value }
  draftFilter.value = next
  applied.value = next
  pageNo.value = 1
  void loadList()
}

function handlePrevPage() {
  if (pageNo.value <= 1) return
  pageNo.value -= 1
  void loadList()
}

function handleNextPage() {
  if (!hasNext.value) return
  pageNo.value += 1
  void loadList()
}

function handleSizeChange(size: number) {
  pageSize.value = size
  pageNo.value = 1
  void loadList()
}

function handleJumpPage(page: number) {
  pageNo.value = page
  void loadList()
}

async function loadCount() {
  if (countLoading.value) return
  countLoading.value = true
  try {
    const result = await listWithdrawals({
      ...buildListParams(),
      pageNo: 1,
      pageSize: 1,
      withTotal: true,
    })
    count.value = result.total ?? 0
  } catch (error) {
    notifyError(error, '查询总条数失败')
  } finally {
    countLoading.value = false
  }
}

function openDetail(record: WithdrawalSummaryView) {
  selectedId.value = record.id
  drawerOpen.value = true
}

function revealPayee(row: WithdrawalSummaryView): Promise<string> {
  return getPayeePlaintext(row.id).then(formatPayeePlaintext)
}

function openDistributorDetail(distributorId: EntityId) {
  selectedDistributorId.value = distributorId
  distributorDrawerOpen.value = true
}

onMounted(() => {
  void loadList()
})
</script>

<template>
  <div class="withdrawal-list-page document-page">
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
      default-time-field="createdAt"
      :sort-by="sortBy"
      :sort-dir="sortDir"
      :loading="loading"
      @search="handleSearch"
      @reset="handleReset"
      @draft-change="handleDraftChange"
    >
      <div class="filter-field">
        <span class="filter-caption">提现单号</span>
        <el-input
          v-model="draft.withdrawNo"
          class="filter-control"
          placeholder="提现单号"
          clearable
        />
      </div>
      <div class="filter-field">
        <span class="filter-caption">分销商 ID</span>
        <el-input
          v-model="draft.distributorId"
          class="filter-control filter-control--short"
          placeholder="分销商 ID"
          clearable
          inputmode="numeric"
        />
      </div>
      <div class="filter-field">
        <span class="filter-caption">状态</span>
        <el-select
          v-model="draft.status"
          class="filter-control"
          placeholder="全部状态"
          clearable
        >
          <el-option
            v-for="item in statusOptions"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
      </div>
      <div class="filter-field">
        <span class="filter-caption">打款渠道</span>
        <el-select
          v-model="draft.payoutChannel"
          class="filter-control filter-control--short"
          placeholder="全部渠道"
          clearable
        >
          <el-option
            v-for="item in channelOptions"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
      </div>
    </DocumentFilterBar>

    <div class="apple-card table-card">
      <el-table
        ref="tableRef"
        row-key="id"
        class="apple-table"
        :data="items"
        v-loading="loading"
        :default-sort="defaultSort"
        style="width: 100%"
        show-summary
        :summary-method="summaryMethod"
        @sort-change="handleSortChange"
      >
        <el-table-column prop="withdrawNo" label="提现单号" width="180" fixed="left" sortable="custom">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.withdrawNo }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="distributorId" label="分销商 ID" width="110" sortable="custom">
          <template #default="{ row }">
            <el-button link type="primary" size="small" class="id-link" @click="openDistributorDetail(row.distributorId)">
              {{ row.distributorId }}
            </el-button>
          </template>
        </el-table-column>
        <el-table-column prop="applyAmount" label="申请金额" width="130" align="right" sortable="custom">
          <template #default="{ row }">
            <MoneyText :cents="row.applyAmount" :colorize="false" />
          </template>
        </el-table-column>
        <el-table-column prop="feeAmount" label="手续费" width="110" align="right" sortable="custom">
          <template #default="{ row }">
            <MoneyText :cents="row.feeAmount" :colorize="false" />
          </template>
        </el-table-column>
        <el-table-column prop="actualAmount" label="实到金额" width="130" align="right" sortable="custom">
          <template #default="{ row }">
            <MoneyText :cents="row.actualAmount" :colorize="false" />
          </template>
        </el-table-column>
        <el-table-column prop="payoutChannel" label="打款渠道" width="100" sortable="custom">
          <template #default="{ row }">
            {{ PAYOUT_CHANNEL_LABELS[row.payoutChannel as PayoutChannel] ?? row.payoutChannel }}
          </template>
        </el-table-column>
        <el-table-column prop="payeeInfoMasked" label="收款信息（脱敏）" width="260" show-overflow-tooltip sortable="custom">
          <template #default="{ row }">
            <PiiPlaintextButton
              :masked-value="row.payeeInfoMasked || '-'"
              :fetcher="() => revealPayee(row as WithdrawalSummaryView)"
            />
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="100" sortable="custom">
          <template #default="{ row }">
            <StatusBadge
              :tone="WITHDRAWAL_STATUS_META[row.status as WithdrawalStatus]?.tone ?? 'neutral'"
              :label="WITHDRAWAL_STATUS_META[row.status as WithdrawalStatus]?.label ?? row.status"
            />
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="申请时间" width="170" sortable="custom">
          <template #default="{ row }">
            <span class="tabular-nums">{{ formatDateTime(row.createdAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="reviewedAt" label="审核时间" width="170" sortable="custom">
          <template #default="{ row }">
            <span class="tabular-nums">{{ formatDateTime(row.reviewedAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="paidAt" label="打款时间" width="170" sortable="custom">
          <template #default="{ row }">
            <span class="tabular-nums">{{ formatDateTime(row.paidAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="90" fixed="right" align="right">
          <template #default="{ row }">
            <el-button link size="small" @click="openDetail(row as WithdrawalSummaryView)">详情</el-button>
          </template>
        </el-table-column>

        <template #empty>
          <el-empty :description="hasAppliedCondition ? '当前筛选条件下无匹配记录' : '暂无提现申请'" />
        </template>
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

    <WithdrawalDetailDrawer v-model:open="drawerOpen" :withdrawal-id="selectedId" @changed="loadList" />
    <DistributorDetailDrawer
      :open="distributorDrawerOpen"
      :distributor-id="selectedDistributorId"
      @close="distributorDrawerOpen = false"
    />
  </div>
</template>

<style scoped>
.id-link {
  padding: 0;
  font-variant-numeric: tabular-nums;
}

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

.table-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 16px;
}
</style>
