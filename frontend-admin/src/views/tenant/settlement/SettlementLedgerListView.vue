<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import MoneyText from '@/components/MoneyText.vue'
import StatusBadge, { type StatusBadgeTone } from '@/components/StatusBadge.vue'
import DocumentFilterBar, {
  type DocumentFilterQuery,
  type FilterOption,
} from '@/components/DocumentFilterBar.vue'
import ExportCsvButton from '@/components/ExportCsvButton.vue'
import { buildDocumentExportParams } from '@/utils/documentExport'
import {
  listSettlementLedger,
  type LedgerBizType,
  type LedgerEntryView,
  type SettlementBucket,
  type SettlementLedgerListQuery,
} from '@/api/settlementAccount'

const TIME_FIELD_OPTIONS: FilterOption[] = [
  { label: '记账时间', value: 'createdAt' },
]

const SORT_BY_OPTIONS: FilterOption[] = [
  { label: '记账时间', value: 'createdAt' },
  { label: '变动金额', value: 'deltaAmount' },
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
const total = ref(0)
const pageNo = ref(1)
const pageSize = ref(20)
const loading = ref(false)
const searched = ref(false)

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
    const result = await listSettlementLedger(buildQuery())
    rows.value = result.items ?? []
    total.value = result.total ?? 0
  } catch (error) {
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
  handleSearch(query)
}

function handlePageChange(nextPage: number, nextSize: number) {
  pageNo.value = nextPage
  pageSize.value = nextSize
  void load()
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
  <div class="settlement-ledger-page">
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
      :sort-by-options="SORT_BY_OPTIONS"
      default-time-field="createdAt"
      default-sort-by="createdAt"
      default-sort-dir="DESC"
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

    <div class="apple-card apple-table">
      <el-table
        v-loading="loading"
        row-key="id"
        :data="rows"
        :style="{ width: '100%' }"
      >
        <el-table-column label="流水 ID" width="150">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.id }}</span>
          </template>
        </el-table-column>
        <el-table-column label="账户 ID" width="140">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.accountId }}</span>
          </template>
        </el-table-column>
        <el-table-column label="分销商 ID" width="120">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.distributorId }}</span>
          </template>
        </el-table-column>
        <el-table-column label="业务类型" width="150">
          <template #default="{ row }">
            {{ BIZ_TYPE_LABELS[row.bizType as LedgerBizType] ?? row.bizType }}
          </template>
        </el-table-column>
        <el-table-column label="业务单号" width="180">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.bizNo || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="资金桶" width="120">
          <template #default="{ row }">
            <StatusBadge
              :tone="BUCKET_TONES[row.bucket as SettlementBucket] ?? 'neutral'"
              :label="BUCKET_LABELS[row.bucket as SettlementBucket] ?? row.bucket"
            />
          </template>
        </el-table-column>
        <el-table-column label="变动金额" width="130" align="right">
          <template #default="{ row }">
            <MoneyText :cents="row.deltaAmount" />
          </template>
        </el-table-column>
        <el-table-column label="变动前余额" width="130" align="right">
          <template #default="{ row }">
            <MoneyText :cents="row.balanceBefore" :colorize="false" />
          </template>
        </el-table-column>
        <el-table-column label="变动后余额" width="130" align="right">
          <template #default="{ row }">
            <MoneyText :cents="row.balanceAfter" :colorize="false" />
          </template>
        </el-table-column>
        <el-table-column label="记账时间" width="170">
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

      <div class="pagination-bar">
        <el-pagination
          v-model:current-page="pageNo"
          v-model:page-size="pageSize"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next"
          @change="handlePageChange"
        />
      </div>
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

.pagination-bar {
  display: flex;
  justify-content: flex-end;
  padding-top: 12px;
}
</style>
