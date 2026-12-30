<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, type TableInstance } from 'element-plus'
import { ApiError } from '@/api/http'
import {
  isCallbackSortBy,
  listCallbackLogs,
  type CallbackEventType,
  type CallbackLogItemView,
  type CallbackProcessStatus,
  type CallbackSortBy,
} from '@/api/callbackLog'
import type { SortDir, EntityId} from '@/api/types'
import DocumentCountHint from '@/components/DocumentCountHint.vue'
import DocumentPager from '@/components/DocumentPager.vue'
import DocumentFilterBar from '@/components/DocumentFilterBar.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import CallbackLogDetailDrawer from './components/CallbackLogDetailDrawer.vue'

interface CallbackFilterQuery {
  timeField: string
  from: string | undefined
  to: string | undefined
  sortBy: string
  sortDir: SortDir
}

const EVENT_TYPE_OPTIONS: { label: string; value: CallbackEventType }[] = [
  { label: '订单支付', value: 'ORDER_PAID' },
  { label: '订单发货', value: 'ORDER_SHIPPED' },
  { label: '订单签收', value: 'ORDER_RECEIVED' },
  { label: '订单完成', value: 'ORDER_COMPLETED' },
  { label: '逆向申请', value: 'REVERSE_APPLIED' },
  { label: '逆向退款', value: 'REVERSE_REFUNDED' },
  { label: '逆向关闭', value: 'REVERSE_CLOSED' },
]

const PROCESS_STATUS_OPTIONS: { label: string; value: CallbackProcessStatus }[] = [
  { label: '已接收', value: 'RECEIVED' },
  { label: '处理成功', value: 'PROCESSED' },
  { label: '处理失败', value: 'FAILED' },
]

const EVENT_TYPE_LABELS: Record<CallbackEventType, string> = {
  ORDER_PAID: '订单支付',
  ORDER_SHIPPED: '订单发货',
  ORDER_RECEIVED: '订单签收',
  ORDER_COMPLETED: '订单完成',
  REVERSE_APPLIED: '逆向申请',
  REVERSE_REFUNDED: '逆向退款',
  REVERSE_CLOSED: '逆向关闭',
}

const PROCESS_STATUS_META: Record<
  CallbackProcessStatus,
  { label: string; tone: 'success' | 'warning' | 'error' }
> = {
  RECEIVED: { label: '已接收', tone: 'warning' },
  PROCESSED: { label: '处理成功', tone: 'success' },
  FAILED: { label: '处理失败', tone: 'error' },
}

/** 时间字段固定为 createdAt；排序白名单仅允许 id / createdAt */
const TIME_FIELD_OPTIONS = [{ label: '创建时间', value: 'createdAt' }]

const filters = reactive<{
  channelCode: string
  eventType: CallbackEventType | undefined
  processStatus: CallbackProcessStatus | undefined
  eventId: string
}>({
  channelCode: '',
  eventType: undefined,
  processStatus: undefined,
  eventId: '',
})

const from = ref<string | undefined>(undefined)
const to = ref<string | undefined>(undefined)
const sortBy = ref<CallbackSortBy>('id')
const sortDir = ref<SortDir>('DESC')
const defaultSort = { prop: 'id', order: 'descending' as const }
const tableRef = ref<TableInstance>()

const items = ref<CallbackLogItemView[]>([])
const count = ref<number | null>(null)
const countLoading = ref(false)
const pageNo = ref(1)
const pageSize = ref(20)
const loading = ref(false)
const hasNext = computed(() => items.value.length >= pageSize.value)

const drawerOpen = ref(false)
const selectedLogId = ref<EntityId | null>(null)

const hasActiveFilter = computed(
  () =>
    Boolean(filters.channelCode.trim()) ||
    Boolean(filters.eventId.trim()) ||
    filters.eventType !== undefined ||
    filters.processStatus !== undefined ||
    from.value !== undefined ||
    to.value !== undefined,
)

const emptyDescription = computed(() =>
  hasActiveFilter.value ? '当前筛选条件下无匹配记录' : '暂无回调日志',
)

function formatDateTime(value: string | null | undefined): string {
  if (!value) return '-'
  return value.replace('T', ' ')
}

function handleSearch(query: CallbackFilterQuery) {
  from.value = query.from
  to.value = query.to
  sortBy.value = isCallbackSortBy(query.sortBy) ? query.sortBy : 'id'
  sortDir.value = query.sortDir
  pageNo.value = 1
  void loadCallbacks()
}

function handleReset(query: CallbackFilterQuery) {
  filters.channelCode = ''
  filters.eventType = undefined
  filters.processStatus = undefined
  filters.eventId = ''
  tableRef.value?.clearSort()
  sortBy.value = 'id'
  sortDir.value = 'DESC'
  from.value = query.from
  to.value = query.to
  pageNo.value = 1
  void loadCallbacks()
}

function handleSortChange({ prop, order }: { prop: string | null; order: 'ascending' | 'descending' | null }) {
  if (!order || !prop) {
    sortBy.value = 'id'
    sortDir.value = 'DESC'
  } else {
    sortBy.value = isCallbackSortBy(prop) ? prop : 'id'
    sortDir.value = order === 'ascending' ? 'ASC' : 'DESC'
  }
  pageNo.value = 1
  void loadCallbacks()
}

function handlePrevPage() {
  if (pageNo.value <= 1) return
  pageNo.value -= 1
  void loadCallbacks()
}

function handleNextPage() {
  if (!hasNext.value) return
  pageNo.value += 1
  void loadCallbacks()
}

function handleSizeChange(size: number) {
  pageSize.value = size
  pageNo.value = 1
  void loadCallbacks()
}

function handleJumpPage(page: number) {
  pageNo.value = page
  void loadCallbacks()
}

async function loadCount() {
  if (countLoading.value) return
  countLoading.value = true
  try {
    const channelCode = filters.channelCode.trim()
    const eventId = filters.eventId.trim()
    const result = await listCallbackLogs({
      channelCode: channelCode || undefined,
      eventType: filters.eventType,
      processStatus: filters.processStatus,
      eventId: eventId || undefined,
      from: from.value || undefined,
      to: to.value || undefined,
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

function openDetail(record: CallbackLogItemView) {
  selectedLogId.value = record.id
  drawerOpen.value = true
}

async function loadCallbacks() {
  loading.value = true
  try {
    const channelCode = filters.channelCode.trim()
    const eventId = filters.eventId.trim()
    const result = await listCallbackLogs({
      channelCode: channelCode || undefined,
      eventType: filters.eventType,
      processStatus: filters.processStatus,
      eventId: eventId || undefined,
      from: from.value || undefined,
      to: to.value || undefined,
      sortBy: isCallbackSortBy(sortBy.value) ? sortBy.value : 'id',
      sortDir: sortDir.value,
      pageNo: pageNo.value,
      pageSize: pageSize.value,
      withTotal: false,
    })
    items.value = result.items ?? []
    count.value = null
  } catch (error) {
    items.value = []
    count.value = null
    ElMessage.error(error instanceof ApiError ? error.message : '加载回调日志失败，请稍后重试')
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  void loadCallbacks()
})
</script>

<template>
  <div class="callback-log-page document-page">
    <PageHeader title="回调日志" subtitle="查看外部渠道回调的验签入库结果、处理状态与失败原因（只读排查，不支持后台重放）" />

    <DocumentFilterBar
      :time-field-options="TIME_FIELD_OPTIONS"
      default-time-field="createdAt"
      :sort-by="sortBy"
      :sort-dir="sortDir"
      :loading="loading"
      @search="handleSearch"
      @reset="handleReset"
    >
      <div class="custom-filter-item">
        <span class="custom-filter-label">外部渠道</span>
        <el-input
          v-model="filters.channelCode"
          clearable
          placeholder="渠道编码，如 MALL01"
          class="filter-input"
          @keyup.enter="handleSearch({ timeField: 'createdAt', from, to, sortBy, sortDir })"
        />
      </div>
      <div class="custom-filter-item">
        <span class="custom-filter-label">事件类型</span>
        <el-select
          v-model="filters.eventType"
          clearable
          placeholder="全部事件"
          class="filter-select"
        >
          <el-option
            v-for="item in EVENT_TYPE_OPTIONS"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
      </div>
      <div class="custom-filter-item">
        <span class="custom-filter-label">处理状态</span>
        <el-select
          v-model="filters.processStatus"
          clearable
          placeholder="全部状态"
          class="filter-select"
        >
          <el-option
            v-for="item in PROCESS_STATUS_OPTIONS"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
      </div>
      <div class="custom-filter-item">
        <span class="custom-filter-label">幂等键 / 外部单号</span>
        <el-input
          v-model="filters.eventId"
          clearable
          placeholder="外部事件 ID"
          class="filter-input"
          @keyup.enter="handleSearch({ timeField: 'createdAt', from, to, sortBy, sortDir })"
        />
      </div>
    </DocumentFilterBar>

    <div class="apple-card table-card">
      <el-table
        ref="tableRef"
        v-loading="loading"
        class="apple-table"
        row-key="id"
        :data="items"
        :default-sort="defaultSort"
        style="width: 100%"
        @sort-change="handleSortChange"
      >
        <el-table-column prop="createdAt" label="创建时间" width="170" sortable="custom">
          <template #default="{ row }">
            <span class="tabular-nums">{{ formatDateTime(row.createdAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="channelCode" label="渠道" width="120" sortable="custom" />
        <el-table-column prop="eventType" label="事件类型" width="130" sortable="custom">
          <template #default="{ row }">
            {{ EVENT_TYPE_LABELS[row.eventType as CallbackEventType] ?? row.eventType }}
          </template>
        </el-table-column>
        <el-table-column prop="eventId" label="幂等键 / 外部单号" width="240" show-overflow-tooltip sortable="custom">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.eventId }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="processStatus" label="处理状态" width="120" sortable="custom">
          <template #default="{ row }">
            <StatusBadge
              :tone="PROCESS_STATUS_META[row.processStatus as CallbackProcessStatus]?.tone ?? 'neutral'"
              :label="PROCESS_STATUS_META[row.processStatus as CallbackProcessStatus]?.label ?? row.processStatus"
            />
          </template>
        </el-table-column>
        <el-table-column prop="errorMessage" label="失败原因" width="240" show-overflow-tooltip sortable="custom">
          <template #default="{ row }">
            <span v-if="row.errorMessage" class="error-cell" :title="row.errorMessage">
              {{ row.errorMessage }}
            </span>
            <span v-else class="muted">-</span>
          </template>
        </el-table-column>
        <el-table-column prop="updatedAt" label="更新时间" width="170" sortable="custom">
          <template #default="{ row }">
            <span class="tabular-nums">{{ formatDateTime(row.updatedAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="100" fixed="right" align="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openDetail(row)">查看详情</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty :description="emptyDescription" />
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

    <CallbackLogDetailDrawer v-model:open="drawerOpen" :log-id="selectedLogId" />
  </div>
</template>

<style scoped>
.callback-log-page {
  min-width: 0;
}

.table-card {
  padding: 8px 12px 12px;
}

.table-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 12px;
}

.custom-filter-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.custom-filter-label {
  color: var(--apple-text-secondary);
  font-size: 12px;
  font-weight: 500;
  line-height: 18px;
}

.filter-input {
  width: 176px;
}

.filter-select {
  width: 132px;
}

.error-cell {
  color: var(--apple-error-text);
}

.muted {
  color: var(--apple-text-tertiary);
}
</style>
