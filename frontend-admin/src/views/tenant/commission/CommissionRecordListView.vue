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
import { listCommissionRules } from '@/api/commissionRuleList'
import {
  fetchCommissionRuleDetail,
  type CommissionRuleOverrideView,
  type CommissionStrategyType,
  type RuleConfigPayload,
  type RuleStatus,
} from '@/api/commissionRuleEditor'
import type { EntityId, SortDir } from '@/api/types'
import DocumentFilterBar, { type DocumentFilterQuery } from '@/components/DocumentFilterBar.vue'
import DocumentCountHint from '@/components/DocumentCountHint.vue'
import DocumentPager from '@/components/DocumentPager.vue'
import ExportCsvButton from '@/components/ExportCsvButton.vue'
import MoneyText from '@/components/MoneyText.vue'
import PageHeader from '@/components/PageHeader.vue'
import PercentText from '@/components/PercentText.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import type { StatusBadgeTone } from '@/components/StatusBadge.vue'
import CommissionRecordDetailDrawer from './components/CommissionRecordDetailDrawer.vue'
import CommissionRuleDetailDrawer from './components/CommissionRuleDetailDrawer.vue'
import OrderDetailDrawer from '../order/components/OrderDetailDrawer.vue'
import OrderItemDetailDrawer from '../order/components/OrderItemDetailDrawer.vue'
import DistributorDetailDrawer from '../distributor/components/DistributorDetailDrawer.vue'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import { formatLocalDateTime } from '@/utils/time'
import { hasPermission } from '@/utils/permission'
import { buildDocumentFilterQuery } from '@/utils/documentExport'
import { createSummaryMethod } from '@/utils/tableSummary'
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
})
const count = ref<number | null>(null)
const countLoading = ref(false)
const hasNext = computed(() => records.value.length >= pagination.pageSize)
const summaryMethod = createSummaryMethod({
  moneyProps: ['commissionableAmount', 'commissionAmount', 'reversedAmount'],
})

const appliedQuery = ref<CommissionRecordQuery>({ ...DEFAULTS })
// 筛选栏当前草稿（未点「查询」前也实时同步），供导出使用
const draftFilter = ref<DocumentFilterQuery>({ ...DEFAULTS })
let requestSeq = 0

const detailOpen = ref(false)
const detailRecordId = ref<number | null>(null)
const orderDetailOpen = ref(false)
const orderDetailId = ref<EntityId | null>(null)
const itemDetailOpen = ref(false)
const itemDetailId = ref<EntityId | null>(null)
const distributorDetailOpen = ref(false)
const distributorDetailId = ref<EntityId | null>(null)
const ruleDetailOpen = ref(false)
const ruleDetailId = ref<EntityId | null>(null)
const tableRef = ref<TableInstance>()

interface ResolvedRuleContext {
  rule: {
    id: EntityId
    ruleName: string
    version: number
    strategyType: CommissionStrategyType
    status: RuleStatus
    isDefault: boolean
    config: RuleConfigPayload
  }
  overrides: CommissionRuleOverrideView[]
}

const ruleContexts = ref<ResolvedRuleContext[]>([])

function ruleRank(context: ResolvedRuleContext): number {
  if (context.rule.isDefault && context.rule.status === 'ACTIVE') return 0
  if (context.rule.status === 'ACTIVE') return 1
  return 2
}

function matchesConfig(config: RuleConfigPayload | null | undefined, record: CommissionRecordView): boolean {
  if (!config) return false
  const mode = config.calculationMode ?? 'RATE_BPS'
  if (mode === 'FIXED_AMOUNT') {
    return record.rateBps === 0
  }
  if (record.commissionType === 'DIRECT' || record.commissionType === 'INDIRECT') {
    const rate = config.levelRates?.[String(record.depthLevel)]
    return rate !== undefined && Number(rate) === record.rateBps
  }
  if (record.commissionType === 'TIER_DIFF') {
    const values = Object.values(config.tierDiffRates ?? {})
      .map(Number)
      .filter(Number.isFinite)
      .sort((a, b) => a - b)
    let previous = 0
    for (const value of values) {
      if (value - previous === record.rateBps) return true
      previous = value
    }
    return false
  }
  return false
}

function matchesRule(context: ResolvedRuleContext, record: CommissionRecordView): boolean {
  const strategy = context.rule.strategyType
  const isLevel = record.commissionType === 'DIRECT' || record.commissionType === 'INDIRECT'
  if (isLevel && strategy === 'TIER_DIFF') return false
  if (record.commissionType === 'TIER_DIFF' && strategy === 'MULTI_LEVEL_RATE') return false
  if (matchesConfig(context.rule.config, record)) return true
  return context.overrides.some(
    (override) => override.participate && matchesConfig(override.overrideConfig, record),
  )
}

const ruleByRecordId = computed(() => {
  const contexts = [...ruleContexts.value].sort((a, b) => ruleRank(a) - ruleRank(b))
  const map = new Map<EntityId, ResolvedRuleContext | null>()
  for (const record of records.value) {
    const matched = contexts.find((context) => matchesRule(context, record)) ?? contexts[0] ?? null
    map.set(record.id, matched)
  }
  return map
})

function ruleFor(record: CommissionRecordView): ResolvedRuleContext | null {
  return ruleByRecordId.value.get(record.id) ?? null
}

function ruleNameFor(record: CommissionRecordView): string {
  return ruleFor(record)?.rule.ruleName ?? '-'
}

async function loadRuleContexts() {
  try {
    const page = await listCommissionRules({ pageNo: 1, pageSize: 100 })
    const contexts = await Promise.all(
      page.items.map(async (item): Promise<ResolvedRuleContext> => {
        try {
          const detail = await fetchCommissionRuleDetail(item.id)
          return {
            rule: {
              id: detail.rule.id,
              ruleName: detail.rule.ruleName,
              version: detail.rule.version,
              strategyType: detail.rule.strategyType,
              status: detail.rule.status,
              isDefault: detail.rule.isDefault,
              config: detail.rule.ruleConfig ?? {},
            },
            overrides: detail.overrides ?? [],
          }
        } catch {
          return {
            rule: {
              id: item.id,
              ruleName: item.ruleName,
              version: item.version,
              strategyType: item.strategyType,
              status: item.status,
              isDefault: item.isDefault,
              config: item.ruleConfig ?? {},
            },
            overrides: [],
          }
        }
      }),
    )
    ruleContexts.value = contexts
  } catch {
    ruleContexts.value = []
  }
}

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
      withTotal: false,
    })
    if (seq !== requestSeq) return
    records.value = result.items
    count.value = null
  } catch (error) {
    if (seq !== requestSeq) return
    records.value = []
    count.value = null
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

function handlePrevPage() {
  if (pagination.current <= 1) return
  pagination.current -= 1
  void fetchRecords()
}

function handleNextPage() {
  if (!hasNext.value) return
  pagination.current += 1
  void fetchRecords()
}

function handleSizeChange(size: number) {
  pagination.pageSize = size
  pagination.current = 1
  void fetchRecords()
}

function handleJumpPage(page: number) {
  pagination.current = page
  void fetchRecords()
}

async function loadCount() {
  if (countLoading.value) return
  countLoading.value = true
  try {
    const result = await listCommissionRecords({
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

function openDetail(recordId: number) {
  detailRecordId.value = recordId
  detailOpen.value = true
}

function openOrderDetail(orderId: EntityId) {
  orderDetailId.value = orderId
  orderDetailOpen.value = true
}

function openOrderItemDetail(itemId: EntityId) {
  itemDetailId.value = itemId
  itemDetailOpen.value = true
}

function openDistributorDetail(distributorId: EntityId) {
  distributorDetailId.value = distributorId
  distributorDetailOpen.value = true
}

function openRuleDetail(ruleId: EntityId) {
  ruleDetailId.value = ruleId
  ruleDetailOpen.value = true
}

function openRuleDetailByRecord(record: CommissionRecordView) {
  const context = ruleFor(record)
  if (context) {
    openRuleDetail(context.rule.id)
  }
}

void fetchRecords()
void loadRuleContexts()
</script>

<template>
  <div class="commission-record-page document-page">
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

    <div class="apple-card table-card">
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
        show-summary
        :summary-method="summaryMethod"
        @sort-change="handleSortChange"
      >
        <el-table-column prop="id" label="明细 ID" width="130" sortable="custom">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.id }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="orderId" label="关联分销订单" width="150" sortable="custom">
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              size="small"
              class="id-link"
              @click="openOrderDetail(row.orderId)"
            >
              {{ row.orderId }}
            </el-button>
          </template>
        </el-table-column>
        <el-table-column prop="orderItemId" label="订单行 ID" width="140" sortable="custom">
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              size="small"
              class="id-link"
              @click="openOrderItemDetail(row.orderItemId)"
            >
              {{ row.orderItemId }}
            </el-button>
          </template>
        </el-table-column>
        <el-table-column prop="beneficiaryDistributorId" label="受益分销商 ID" width="140" sortable="custom">
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              size="small"
              class="id-link"
              @click="openDistributorDetail(row.beneficiaryDistributorId)"
            >
              {{ row.beneficiaryDistributorId }}
            </el-button>
          </template>
        </el-table-column>
        <el-table-column label="分润规则" width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <el-button
              v-if="ruleFor(row as CommissionRecordView)"
              link
              type="primary"
              size="small"
              class="id-link"
              @click="openRuleDetailByRecord(row as CommissionRecordView)"
            >
              {{ ruleNameFor(row as CommissionRecordView) }}
            </el-button>
            <span v-else class="secondary">-</span>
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
        <el-table-column label="操作" width="100" fixed="right" align="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openDetail(row.id)">查看详情</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty :description="emptyText" />
        </template>
      </el-table>

      <div class="table-footer">
        <DocumentCountHint :count="count" :loading="countLoading" @request="loadCount" />
        <DocumentPager
          :page-no="pagination.current"
          :has-next="hasNext"
          :page-size="pagination.pageSize"
          :loading="loading"
          @prev="handlePrevPage"
          @next="handleNextPage"
          @size-change="handleSizeChange"
          @jump="handleJumpPage"
        />
      </div>
    </div>

    <CommissionRecordDetailDrawer v-model:open="detailOpen" :record-id="detailRecordId" />
    <OrderDetailDrawer v-model:open="orderDetailOpen" :order-id="orderDetailId" />
    <OrderItemDetailDrawer v-model:open="itemDetailOpen" :item-id="itemDetailId" />
    <DistributorDetailDrawer
      :open="distributorDetailOpen"
      :distributor-id="distributorDetailId"
      @close="distributorDetailOpen = false"
    />
    <CommissionRuleDetailDrawer v-model:open="ruleDetailOpen" :rule-id="ruleDetailId" />
  </div>
</template>

<style scoped>
.id-link {
  padding: 0;
  font-variant-numeric: tabular-nums;
}

.secondary-link {
  color: var(--apple-text-secondary);
}

.extra-filter {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.extra-filter-label {
  color: var(--apple-text-secondary);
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
  color: var(--apple-text-tertiary);
  font-size: 12px;
}

.table-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 12px;
}
</style>
