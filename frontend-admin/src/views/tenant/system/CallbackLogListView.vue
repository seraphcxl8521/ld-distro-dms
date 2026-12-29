<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { message } from 'ant-design-vue'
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
const SORT_BY_OPTIONS: { label: string; value: CallbackSortBy }[] = [
  { label: '日志 ID', value: 'id' },
  { label: '创建时间', value: 'createdAt' },
]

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

const items = ref<CallbackLogItemView[]>([])
const total = ref(0)
const pageNo = ref(1)
const pageSize = ref(20)
const loading = ref(false)

const drawerOpen = ref(false)
const selectedLogId = ref<EntityId | null>(null)

const columns = [
  { title: '创建时间', dataIndex: 'createdAt', key: 'createdAt', width: 170 },
  { title: '渠道', dataIndex: 'channelCode', key: 'channelCode', width: 120 },
  { title: '事件类型', dataIndex: 'eventType', key: 'eventType', width: 130 },
  { title: '幂等键 / 外部单号', dataIndex: 'eventId', key: 'eventId', width: 240, ellipsis: true },
  { title: '处理状态', dataIndex: 'processStatus', key: 'processStatus', width: 120 },
  { title: '失败原因', dataIndex: 'errorMessage', key: 'errorMessage', width: 240, ellipsis: true },
  { title: '更新时间', dataIndex: 'updatedAt', key: 'updatedAt', width: 170 },
  { title: '操作', key: 'action', width: 100, fixed: 'right' as const },
]

const pagination = computed(() => ({
  current: pageNo.value,
  pageSize: pageSize.value,
  total: total.value,
  showSizeChanger: true,
  showTotal: (count: number) => `共 ${count} 条`,
}))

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
  handleSearch(query)
}

function handleTableChange(next: { current?: number; pageSize?: number }) {
  const nextPageSize = next.pageSize ?? pageSize.value
  if (nextPageSize !== pageSize.value) {
    pageSize.value = nextPageSize
    pageNo.value = 1
  } else {
    pageNo.value = next.current ?? pageNo.value
  }
  void loadCallbacks()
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
    })
    items.value = result.items ?? []
    total.value = result.total ?? 0
    if (result.pageNo) pageNo.value = result.pageNo
    if (result.pageSize) pageSize.value = result.pageSize
  } catch (error) {
    message.error(error instanceof ApiError ? error.message : '加载回调日志失败，请稍后重试')
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  void loadCallbacks()
})
</script>

<template>
  <div class="callback-log-page">
    <PageHeader title="回调日志" subtitle="查看外部渠道回调的验签入库结果、处理状态与失败原因（只读排查，不支持后台重放）" />

    <DocumentFilterBar
      :time-field-options="TIME_FIELD_OPTIONS"
      :sort-by-options="SORT_BY_OPTIONS"
      default-time-field="createdAt"
      default-sort-by="id"
      default-sort-dir="DESC"
      :loading="loading"
      @search="handleSearch"
      @reset="handleReset"
    >
      <div class="custom-filter-item">
        <span class="custom-filter-label">外部渠道</span>
        <a-input
          v-model:value="filters.channelCode"
          allow-clear
          placeholder="渠道编码，如 MALL01"
          class="filter-input"
          @press-enter="handleSearch({ timeField: 'createdAt', from, to, sortBy, sortDir })"
        />
      </div>
      <div class="custom-filter-item">
        <span class="custom-filter-label">事件类型</span>
        <a-select
          v-model:value="filters.eventType"
          :options="EVENT_TYPE_OPTIONS"
          allow-clear
          placeholder="全部事件"
          class="filter-select"
        />
      </div>
      <div class="custom-filter-item">
        <span class="custom-filter-label">处理状态</span>
        <a-select
          v-model:value="filters.processStatus"
          :options="PROCESS_STATUS_OPTIONS"
          allow-clear
          placeholder="全部状态"
          class="filter-select"
        />
      </div>
      <div class="custom-filter-item">
        <span class="custom-filter-label">幂等键 / 外部单号</span>
        <a-input
          v-model:value="filters.eventId"
          allow-clear
          placeholder="外部事件 ID"
          class="filter-input"
          @press-enter="handleSearch({ timeField: 'createdAt', from, to, sortBy, sortDir })"
        />
      </div>
    </DocumentFilterBar>

    <div class="apple-card table-card">
      <a-table
        class="apple-table"
        row-key="id"
        :columns="columns"
        :data-source="items"
        :loading="loading"
        :pagination="pagination"
        :scroll="{ x: 1280 }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'createdAt'">
            <span class="tabular-nums">{{ formatDateTime(record.createdAt) }}</span>
          </template>
          <template v-else-if="column.key === 'eventType'">
            {{ EVENT_TYPE_LABELS[record.eventType as CallbackEventType] ?? record.eventType }}
          </template>
          <template v-else-if="column.key === 'eventId'">
            <span class="tabular-nums">{{ record.eventId }}</span>
          </template>
          <template v-else-if="column.key === 'processStatus'">
            <StatusBadge
              :tone="PROCESS_STATUS_META[record.processStatus as CallbackProcessStatus]?.tone ?? 'neutral'"
              :label="PROCESS_STATUS_META[record.processStatus as CallbackProcessStatus]?.label ?? record.processStatus"
            />
          </template>
          <template v-else-if="column.key === 'errorMessage'">
            <span v-if="record.errorMessage" class="error-cell" :title="record.errorMessage">
              {{ record.errorMessage }}
            </span>
            <span v-else class="muted">-</span>
          </template>
          <template v-else-if="column.key === 'updatedAt'">
            <span class="tabular-nums">{{ formatDateTime(record.updatedAt) }}</span>
          </template>
          <template v-else-if="column.key === 'action'">
            <a-button type="link" size="small" @click="openDetail(record)">查看详情</a-button>
          </template>
        </template>
        <template #emptyText>
          <a-empty :description="emptyDescription" />
        </template>
      </a-table>
    </div>

    <CallbackLogDetailDrawer v-model:open="drawerOpen" :log-id="selectedLogId" />
  </div>
</template>

<style scoped>
.callback-log-page {
  min-width: 0;
}

.table-card {
  padding: 8px 12px 4px;
}

.custom-filter-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.custom-filter-label {
  color: #6e6e73;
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
  color: #d70015;
}

.muted {
  color: #86868b;
}
</style>
