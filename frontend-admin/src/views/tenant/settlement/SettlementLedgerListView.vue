<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, type TableInstance } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import MoneyText from '@/components/MoneyText.vue'
import StatusBadge, { type StatusBadgeTone } from '@/components/StatusBadge.vue'
import DocumentFilterBar, {
  type DocumentFilterQuery,
  type FilterOption,
} from '@/components/DocumentFilterBar.vue'
import DocumentCountHint from '@/components/DocumentCountHint.vue'
import DocumentPager from '@/components/DocumentPager.vue'
import ExportCsvButton from '@/components/ExportCsvButton.vue'
import { buildDocumentExportParams } from '@/utils/documentExport'
import { createSummaryMethod } from '@/utils/tableSummary'
import { useTableSort } from '@/composables/useTableSort'
import {
  listSettlementLedger,
  type LedgerBizType,
  type LedgerEntryView,
  type SettlementBucket,
  type SettlementLedgerListQuery,
} from '@/api/settlementAccount'
import { listTenantOrders } from '@/api/order'
import { fetchReverseOrders } from '@/api/orderSub'
import { listWithdrawals } from '@/api/withdrawal'
import OrderDetailDrawer from '../order/components/OrderDetailDrawer.vue'
import ReverseOrderDetailDrawer from '../order/components/ReverseOrderDetailDrawer.vue'
import WithdrawalDetailDrawer from './components/WithdrawalDetailDrawer.vue'
import SettlementAccountDetailDrawer from './components/SettlementAccountDetailDrawer.vue'
import DistributorDetailDrawer from '../distributor/components/DistributorDetailDrawer.vue'
import type { EntityId } from '@/api/types'

const TIME_FIELD_OPTIONS: FilterOption[] = [
  { label: '记账时间', value: 'createdAt' },
]

const BIZ_TYPE_LABELS: Record<LedgerBizType, string> = {
  COMM_FREEZE: '分润冻结',
  COMM_SETTLE: '分润结算',
  ARREARS_OFFSET: '欠款抵扣',
  REV_DEDUCT_FROZEN: '冲正扣减冻结',
  REV_DEDUCT_WITHDRAWABLE: '冲正扣减可提现',
  REV_TO_ARREARS: '冲正记入欠款',
  WITHDRAW_FREEZE: '提现冻结',
  WITHDRAW_SUCCESS: '提现成功',
  WITHDRAW_REFUND: '提现退回',
  MANUAL_CLEARANCE: '人工核销',
}

const BIZ_TYPE_OPTIONS = (Object.keys(BIZ_TYPE_LABELS) as LedgerBizType[]).map((value) => ({
  label: BIZ_TYPE_LABELS[value],
  value,
}))

const BUCKET_LABELS: Record<SettlementBucket, string> = {
  FROZEN: '冻结余额',
  WITHDRAWABLE: '可提现余额',
  PENDING_WITHDRAW: '提现中金额',
  ARREARS: '待抵扣欠款',
}

const BUCKET_TONES: Record<SettlementBucket, StatusBadgeTone> = {
  FROZEN: 'warning',
  WITHDRAWABLE: 'success',
  PENDING_WITHDRAW: 'info',
  ARREARS: 'error',
}

const BUCKET_OPTIONS = (Object.keys(BUCKET_LABELS) as SettlementBucket[]).map((value) => ({
  label: BUCKET_LABELS[value],
  value,
}))

const businessFilters = reactive<{
  distributorId: string
  bizType: LedgerBizType | undefined
  bucket: SettlementBucket | undefined
  bizNo: string
}>({
  distributorId: '',
  bizType: undefined,
  bucket: undefined,
  bizNo: '',
})

const appliedQuery = ref<DocumentFilterQuery>({
  timeField: 'createdAt',
  from: undefined,
  to: undefined,
  sortBy: 'createdAt',
  sortDir: 'DESC',
})
// 筛选栏当前草稿（未点「查询」前也实时同步），供导出使用
const draftFilter = ref<DocumentFilterQuery>({ ...appliedQuery.value })

const rows = ref<LedgerEntryView[]>([])
const count = ref<number | null>(null)
const countLoading = ref(false)
const pageNo = ref(1)
const pageSize = ref(20)
const loading = ref(false)
const searched = ref(false)
const hasNext = computed(() => rows.value.length >= pageSize.value)
const summaryMethod = createSummaryMethod({ moneyProps: ['deltaAmount'] })
const tableRef = ref<TableInstance>()

const orderDetailOpen = ref(false)
const orderDetailId = ref<EntityId | null>(null)
const reverseDetailOpen = ref(false)
const reverseDetailId = ref<EntityId | null>(null)
const withdrawalDetailOpen = ref(false)
const withdrawalDetailId = ref<EntityId | null>(null)
const accountDetailOpen = ref(false)
const accountDetailDistributorId = ref<EntityId | null>(null)
const distributorDetailOpen = ref(false)
const distributorDetailId = ref<EntityId | null>(null)
const bizLoadingId = ref<EntityId | null>(null)

const { sortBy, sortDir, defaultSort, handleSortChange, resetSort } = useTableSort({
  defaultSortBy: 'createdAt',
  defaultSortDir: 'DESC',
  onChange: (nextSortBy, nextSortDir) => {
    appliedQuery.value = { ...appliedQuery.value, sortBy: nextSortBy, sortDir: nextSortDir }
    draftFilter.value = { ...draftFilter.value, sortBy: nextSortBy, sortDir: nextSortDir }
    pageNo.value = 1
    searched.value = true
    void load()
  },
})

function normalizedDistributorId(): number | undefined {
  const text = businessFilters.distributorId.trim()
  if (!text) return undefined
  const parsed = Number(text)
  return Number.isSafeInteger(parsed) ? parsed : undefined
}

function invalidDistributorId(): boolean {
  return businessFilters.distributorId.trim() !== '' && normalizedDistributorId() === undefined
}

function buildBusinessParams() {
  return {
    distributorId: normalizedDistributorId(),
    bizType: businessFilters.bizType,
    bucket: businessFilters.bucket,
    bizNo: businessFilters.bizNo.trim() || undefined,
  }
}

function buildQuery(): SettlementLedgerListQuery {
  const query = appliedQuery.value
  return {
    ...buildBusinessParams(),
    timeField: query.timeField,
    from: query.from,
    to: query.to,
    sortBy: query.sortBy,
    sortDir: query.sortDir,
    pageNo: pageNo.value,
    pageSize: pageSize.value,
  }
}

async function load() {
  if (invalidDistributorId()) {
    ElMessage.warning('分销商 ID 必须为整数')
    return
  }
  loading.value = true
  try {
    const result = await listSettlementLedger({ ...buildQuery(), withTotal: false })
    rows.value = result.items ?? []
    count.value = null
  } catch (error) {
    rows.value = []
    count.value = null
    ElMessage.error(error instanceof Error && error.message ? error.message : '加载资金流水失败')
  } finally {
    loading.value = false
  }
}

function handleSearch(query: DocumentFilterQuery) {
  if (invalidDistributorId()) {
    ElMessage.warning('分销商 ID 必须为整数')
    return
  }
  appliedQuery.value = { ...query }
  pageNo.value = 1
  searched.value = true
  void load()
}

function handleDraftChange(query: DocumentFilterQuery) {
  draftFilter.value = query
}

function handleReset(query: DocumentFilterQuery) {
  businessFilters.distributorId = ''
  businessFilters.bizType = undefined
  businessFilters.bucket = undefined
  businessFilters.bizNo = ''
  resetSort(tableRef.value)
  const next = { ...query, sortBy: sortBy.value, sortDir: sortDir.value }
  draftFilter.value = next
  handleSearch(next)
}

function handlePrevPage() {
  if (pageNo.value <= 1) return
  pageNo.value -= 1
  void load()
}

function handleNextPage() {
  if (!hasNext.value) return
  pageNo.value += 1
  void load()
}

function handleSizeChange(size: number) {
  pageSize.value = size
  pageNo.value = 1
  void load()
}

function handleJumpPage(page: number) {
  pageNo.value = page
  void load()
}

async function loadCount() {
  if (countLoading.value) return
  countLoading.value = true
  try {
    const result = await listSettlementLedger({ ...buildQuery(), pageNo: 1, pageSize: 1, withTotal: true })
    count.value = result.total ?? 0
  } catch (error) {
    ElMessage.error(error instanceof Error && error.message ? error.message : '查询总条数失败')
  } finally {
    countLoading.value = false
  }
}

const exportParams = computed(() =>
  buildDocumentExportParams(draftFilter.value, buildBusinessParams()),
)

const hasActiveFilter = computed(
  () =>
    businessFilters.distributorId.trim() !== '' ||
    businessFilters.bizType !== undefined ||
    businessFilters.bucket !== undefined ||
    businessFilters.bizNo.trim() !== '' ||
    appliedQuery.value.from !== undefined ||
    appliedQuery.value.to !== undefined,
)

function formatDateTime(value: string | null | undefined): string {
  if (!value) return '-'
  return value.replace('T', ' ').slice(0, 19)
}

function openAccountDetail(distributorId: EntityId) {
  accountDetailDistributorId.value = distributorId
  accountDetailOpen.value = true
}

function openDistributorDetail(distributorId: EntityId) {
  distributorDetailId.value = distributorId
  distributorDetailOpen.value = true
}

function openOrderDetail(orderId: EntityId) {
  orderDetailId.value = orderId
  orderDetailOpen.value = true
}

function openReverseDetail(reverseOrderId: EntityId) {
  reverseDetailId.value = reverseOrderId
  reverseDetailOpen.value = true
}

function openWithdrawalDetail(withdrawalId: EntityId) {
  withdrawalDetailId.value = withdrawalId
  withdrawalDetailOpen.value = true
}

async function withBizLoading(row: LedgerEntryView, action: () => Promise<void>) {
  if (bizLoadingId.value !== null) return
  bizLoadingId.value = row.id
  try {
    await action()
  } catch (error) {
    ElMessage.error(error instanceof Error && error.message ? error.message : '加载业务单据明细失败')
  } finally {
    bizLoadingId.value = null
  }
}

function openBizDetail(row: LedgerEntryView) {
  if (!row.bizNo || bizLoadingId.value !== null) return
  if (row.bizType === 'MANUAL_CLEARANCE') {
    openAccountDetail(row.distributorId)
    return
  }
  void withBizLoading(row, async () => {
    if (row.bizType === 'COMM_FREEZE' || row.bizType === 'COMM_SETTLE' || row.bizType === 'ARREARS_OFFSET') {
      const result = await listTenantOrders({
        orderNo: row.bizNo,
        pageNo: 1,
        pageSize: 10,
        withTotal: false,
      })
      const match = (result.items ?? []).find((item) => item.orderNo === row.bizNo) ?? result.items?.[0]
      if (!match) {
        ElMessage.warning('未找到对应分销订单')
        return
      }
      openOrderDetail(match.orderId)
      return
    }
    if (
      row.bizType === 'REV_DEDUCT_FROZEN' ||
      row.bizType === 'REV_DEDUCT_WITHDRAWABLE' ||
      row.bizType === 'REV_TO_ARREARS'
    ) {
      const result = await fetchReverseOrders({
        reverseNo: row.bizNo,
        pageNo: 1,
        pageSize: 10,
        withTotal: false,
      })
      const match = (result.items ?? []).find((item) => item.reverseNo === row.bizNo) ?? result.items?.[0]
      if (!match) {
        ElMessage.warning('未找到对应逆向订单')
        return
      }
      openReverseDetail(match.reverseOrderId)
      return
    }
    const result = await listWithdrawals({
      withdrawNo: row.bizNo,
      pageNo: 1,
      pageSize: 10,
      withTotal: false,
    })
    const match = (result.items ?? []).find((item) => item.withdrawNo === row.bizNo) ?? result.items?.[0]
    if (!match) {
      ElMessage.warning('未找到对应提现申请')
      return
    }
    openWithdrawalDetail(match.id)
  })
}

const columns = [
  { title: '流水 ID', key: 'id', width: 150 },
  { title: '账户 ID', key: 'accountId', width: 140 },
  { title: '分销商 ID', key: 'distributorId', width: 120 },
  { title: '业务类型', key: 'bizType', width: 150 },
  { title: '业务单号', key: 'bizNo', width: 180 },
  { title: '资金桶', key: 'bucket', width: 120 },
  { title: '变动金额', key: 'deltaAmount', width: 130, align: 'right' as const },
  { title: '变动前余额', key: 'balanceBefore', width: 130, align: 'right' as const },
  { title: '变动后余额', key: 'balanceAfter', width: 130, align: 'right' as const },
  { title: '记账时间', key: 'createdAt', width: 170 },
]

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="settlement-ledger-page document-page">
    <PageHeader title="资金流水" subtitle="Append-Only 结算账本流水，支持按记账时间、业务类型与资金桶筛选及受控 CSV 导出">
      <template #extra>
        <ExportCsvButton
          url="/settlement/ledger/export"
          :params="exportParams"
        />
      </template>
    </PageHeader>

    <DocumentFilterBar
      :time-field-options="TIME_FIELD_OPTIONS"
      default-time-field="createdAt"
      :sort-by="sortBy"
      :sort-dir="sortDir"
      :loading="loading"
      @search="handleSearch"
      @reset="handleReset"
      @draft-change="handleDraftChange"
    >
      <div class="filter-item">
        <span class="filter-label">分销商 ID</span>
        <el-input
          v-model="businessFilters.distributorId"
          class="filter-input tabular-nums"
          clearable
          placeholder="精确匹配"
          @keyup.enter="handleSearch(appliedQuery)"
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">业务类型</span>
        <el-select v-model="businessFilters.bizType" class="filter-select" clearable placeholder="全部类型">
          <el-option v-for="opt in BIZ_TYPE_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
        </el-select>
      </div>
      <div class="filter-item">
        <span class="filter-label">资金桶</span>
        <el-select v-model="businessFilters.bucket" class="filter-select" clearable placeholder="全部资金桶">
          <el-option v-for="opt in BUCKET_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
        </el-select>
      </div>
      <div class="filter-item">
        <span class="filter-label">业务单号</span>
        <el-input
          v-model="businessFilters.bizNo"
          class="filter-input tabular-nums"
          clearable
          placeholder="模糊匹配"
          @keyup.enter="handleSearch(appliedQuery)"
        />
      </div>
    </DocumentFilterBar>

    <div class="apple-card apple-table table-card">
      <el-table
        ref="tableRef"
        v-loading="loading"
        row-key="id"
        :data="rows"
        :default-sort="defaultSort"
        :style="{ width: '100%' }"
        show-summary
        :summary-method="summaryMethod"
        @sort-change="handleSortChange"
      >
        <el-table-column prop="id" label="流水 ID" width="150" sortable="custom">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.id }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="accountId" label="账户 ID" width="140" sortable="custom">
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              size="small"
              class="id-link"
              @click="openAccountDetail(row.distributorId)"
            >
              {{ row.accountId }}
            </el-button>
          </template>
        </el-table-column>
        <el-table-column prop="distributorId" label="分销商 ID" width="120" sortable="custom">
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              size="small"
              class="id-link"
              @click="openDistributorDetail(row.distributorId)"
            >
              {{ row.distributorId }}
            </el-button>
          </template>
        </el-table-column>
        <el-table-column prop="bizType" label="业务类型" width="150" sortable="custom">
          <template #default="{ row }">
            {{ BIZ_TYPE_LABELS[row.bizType as LedgerBizType] ?? row.bizType }}
          </template>
        </el-table-column>
        <el-table-column prop="bizNo" label="业务单号" width="180" sortable="custom">
          <template #default="{ row }">
            <el-button
              v-if="row.bizNo"
              link
              type="primary"
              size="small"
              class="id-link"
              :loading="bizLoadingId === row.id"
              @click="openBizDetail(row as LedgerEntryView)"
            >
              {{ row.bizNo }}
            </el-button>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column prop="bucket" label="资金桶" width="120" sortable="custom">
          <template #default="{ row }">
            <StatusBadge
              :tone="BUCKET_TONES[row.bucket as SettlementBucket] ?? 'neutral'"
              :label="BUCKET_LABELS[row.bucket as SettlementBucket] ?? row.bucket"
            />
          </template>
        </el-table-column>
        <el-table-column prop="deltaAmount" label="变动金额" width="130" align="right" sortable="custom">
          <template #default="{ row }">
            <MoneyText :cents="row.deltaAmount" />
          </template>
        </el-table-column>
        <el-table-column prop="balanceBefore" label="变动前余额" width="130" align="right" sortable="custom">
          <template #default="{ row }">
            <MoneyText :cents="row.balanceBefore" :colorize="false" />
          </template>
        </el-table-column>
        <el-table-column prop="balanceAfter" label="变动后余额" width="130" align="right" sortable="custom">
          <template #default="{ row }">
            <MoneyText :cents="row.balanceAfter" :colorize="false" />
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="记账时间" width="170" sortable="custom">
          <template #default="{ row }">
            <span class="tabular-nums">{{ formatDateTime(row.createdAt) }}</span>
          </template>
        </el-table-column>

        <template #empty>
          <el-empty :description="searched && hasActiveFilter ? '当前筛选条件下无匹配记录' : '暂无数据'">
            <el-button v-if="searched && hasActiveFilter" @click="handleReset(appliedQuery)">重置筛选</el-button>
          </el-empty>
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

    <OrderDetailDrawer v-model:open="orderDetailOpen" :order-id="orderDetailId" />
    <ReverseOrderDetailDrawer
      v-model:open="reverseDetailOpen"
      :reverse-order-id="reverseDetailId"
    />
    <WithdrawalDetailDrawer
      v-model:open="withdrawalDetailOpen"
      :withdrawal-id="withdrawalDetailId"
    />
    <SettlementAccountDetailDrawer
      v-model:open="accountDetailOpen"
      :distributor-id="accountDetailDistributorId"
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

.filter-select {
  width: 148px;
}

.table-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-top: 12px;
}
</style>
