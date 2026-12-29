<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { message } from 'ant-design-vue'
import PageHeader from '@/components/PageHeader.vue'
import MoneyText from '@/components/MoneyText.vue'
import StatusBadge, { type StatusBadgeTone } from '@/components/StatusBadge.vue'
import DocumentFilterBar, {
  type DocumentFilterQuery,
  type FilterOption,
} from '@/components/DocumentFilterBar.vue'
import ExportCsvButton from '@/components/ExportCsvButton.vue'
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
    message.warning('分销商 ID 必须为整数')
    return
  }
  loading.value = true
  try {
    const result = await listSettlementLedger(buildQuery())
    rows.value = result.items ?? []
    total.value = result.total ?? 0
  } catch (error) {
    message.error(error instanceof Error && error.message ? error.message : '加载资金流水失败')
  } finally {
    loading.value = false
  }
}

function handleSearch(query: DocumentFilterQuery) {
  if (invalidDistributorId()) {
    message.warning('分销商 ID 必须为整数')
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

const exportParams = computed(() => ({
  ...buildBusinessParams(),
  timeField: draftFilter.value.timeField,
  from: draftFilter.value.from,
  to: draftFilter.value.to,
  sortBy: draftFilter.value.sortBy,
  sortDir: draftFilter.value.sortDir,
}))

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
        <a-input
          v-model:value="businessFilters.distributorId"
          class="filter-input tabular-nums"
          allow-clear
          placeholder="精确匹配"
          @press-enter="() => handleSearch(appliedQuery)"
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">业务类型</span>
        <a-select
          v-model:value="businessFilters.bizType"
          class="filter-select"
          allow-clear
          placeholder="全部类型"
          :options="BIZ_TYPE_OPTIONS"
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">资金桶</span>
        <a-select
          v-model:value="businessFilters.bucket"
          class="filter-select"
          allow-clear
          placeholder="全部资金桶"
          :options="BUCKET_OPTIONS"
        />
      </div>
      <div class="filter-item">
        <span class="filter-label">业务单号</span>
        <a-input
          v-model:value="businessFilters.bizNo"
          class="filter-input tabular-nums"
          allow-clear
          placeholder="模糊匹配"
          @press-enter="() => handleSearch(appliedQuery)"
        />
      </div>
    </DocumentFilterBar>

    <div class="apple-card apple-table">
      <a-table
        row-key="id"
        :columns="columns"
        :data-source="rows"
        :loading="loading"
        :pagination="{
          current: pageNo,
          pageSize,
          total,
          showSizeChanger: true,
          showTotal: (value: number) => `共 ${value} 条`,
          onChange: handlePageChange,
        }"
        :scroll="{ x: 1420 }"
      >
        <template #emptyText>
          <a-empty :description="searched && hasActiveFilter ? '当前筛选条件下无匹配记录' : '暂无数据'">
            <a-button v-if="searched && hasActiveFilter" @click="handleReset(appliedQuery)">重置筛选</a-button>
          </a-empty>
        </template>

        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'id'">
            <span class="tabular-nums">{{ record.id }}</span>
          </template>
          <template v-else-if="column.key === 'accountId'">
            <span class="tabular-nums">{{ record.accountId }}</span>
          </template>
          <template v-else-if="column.key === 'distributorId'">
            <span class="tabular-nums">{{ record.distributorId }}</span>
          </template>
          <template v-else-if="column.key === 'bizType'">
            {{ BIZ_TYPE_LABELS[record.bizType as LedgerBizType] ?? record.bizType }}
          </template>
          <template v-else-if="column.key === 'bizNo'">
            <span class="tabular-nums">{{ record.bizNo || '-' }}</span>
          </template>
          <template v-else-if="column.key === 'bucket'">
            <StatusBadge
              :tone="BUCKET_TONES[record.bucket as SettlementBucket] ?? 'neutral'"
              :label="BUCKET_LABELS[record.bucket as SettlementBucket] ?? record.bucket"
            />
          </template>
          <template v-else-if="column.key === 'deltaAmount'">
            <MoneyText :cents="record.deltaAmount" />
          </template>
          <template v-else-if="column.key === 'balanceBefore'">
            <MoneyText :cents="record.balanceBefore" :colorize="false" />
          </template>
          <template v-else-if="column.key === 'balanceAfter'">
            <MoneyText :cents="record.balanceAfter" :colorize="false" />
          </template>
          <template v-else-if="column.key === 'createdAt'">
            <span class="tabular-nums">{{ formatDateTime(record.createdAt) }}</span>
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
</style>
