<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, type TableInstance } from 'element-plus'
import { ApiError } from '@/api/http'
import { listAuditLogs, type AuditLogItemView, type AuditLogQuery } from '@/api/auditLog'
import type { SortDir } from '@/api/types'
import DocumentCountHint from '@/components/DocumentCountHint.vue'
import DocumentFilterBar from '@/components/DocumentFilterBar.vue'
import DocumentPager from '@/components/DocumentPager.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge, { type StatusBadgeTone } from '@/components/StatusBadge.vue'

interface AuditFilterQuery {
  timeField: string
  from: string | undefined
  to: string | undefined
  sortBy: string
  sortDir: SortDir
}

const TIME_FIELD_OPTIONS = [{ label: '操作时间', value: 'createdAt' }]

const CHANNEL_OPTIONS = [
  { label: '租户后台', value: 'tenant' },
  { label: '分销商端', value: 'distributor' },
]

const CHANNEL_LABELS: Record<string, string> = {
  tenant: '租户后台',
  distributor: '分销商端',
  platform: '平台端',
  open: '开放接口',
}

const RESULT_OPTIONS = [
  { label: '成功', value: 'SUCCESS' },
  { label: '失败', value: 'FAIL' },
]

const RESULT_META: Record<string, { label: string; tone: StatusBadgeTone }> = {
  SUCCESS: { label: '成功', tone: 'success' },
  FAIL: { label: '失败', tone: 'error' },
  FAILED: { label: '失败', tone: 'error' },
}

const filters = reactive<{
  operatorId: number | undefined
  channel: string | undefined
  action: string
  result: string | undefined
}>({
  operatorId: undefined,
  channel: undefined,
  action: '',
  result: undefined,
})

const from = ref<string | undefined>(undefined)
const to = ref<string | undefined>(undefined)
const sortBy = ref<'createdAt' | 'id'>('createdAt')
const sortDir = ref<SortDir>('DESC')
const defaultSort = { prop: 'createdAt', order: 'descending' as const }
const tableRef = ref<TableInstance>()

const items = ref<AuditLogItemView[]>([])
const count = ref<number | null>(null)
const countLoading = ref(false)
const pageNo = ref(1)
const pageSize = ref(20)
const loading = ref(false)
const hasNext = computed(() => items.value.length >= pageSize.value)

const hasActiveFilter = computed(
  () =>
    filters.operatorId !== undefined ||
    filters.channel !== undefined ||
    filters.action.trim() !== '' ||
    filters.result !== undefined ||
    from.value !== undefined ||
    to.value !== undefined,
)

const emptyDescription = computed(() =>
  hasActiveFilter.value ? '当前筛选条件下无匹配记录' : '暂无操作日志',
)

function formatDateTime(value: string | null | undefined): string {
  if (!value) return '-'
  return value.replace('T', ' ').replace(/\.\d+.*$/, '')
}

function channelLabel(channel: string): string {
  return CHANNEL_LABELS[channel] ?? channel
}

function resultMeta(result: string) {
  return RESULT_META[result] ?? { label: result, tone: 'neutral' as StatusBadgeTone }
}

function buildQuery(page: number, size: number, withTotal: boolean): AuditLogQuery {
  const action = filters.action.trim()
  return {
    operatorId: filters.operatorId,
    channel: filters.channel,
    action: action || undefined,
    result: filters.result,
    from: from.value || undefined,
    to: to.value || undefined,
    sortBy: sortBy.value,
    sortDir: sortDir.value,
    pageNo: page,
    pageSize: size,
    withTotal,
  }
}

function handleSearch(query: AuditFilterQuery) {
  from.value = query.from
  to.value = query.to
  pageNo.value = 1
  void loadAuditLogs()
}

function handleReset(query: AuditFilterQuery) {
  filters.operatorId = undefined
  filters.channel = undefined
  filters.action = ''
  filters.result = undefined
  tableRef.value?.clearSort()
  sortBy.value = 'createdAt'
  sortDir.value = 'DESC'
  from.value = query.from
  to.value = query.to
  pageNo.value = 1
  void loadAuditLogs()
}

function handleSortChange({ prop, order }: { prop: string | null; order: 'ascending' | 'descending' | null }) {
  if (!order || !prop) {
    sortBy.value = 'createdAt'
    sortDir.value = 'DESC'
  } else {
    sortBy.value = prop === 'id' ? 'id' : 'createdAt'
    sortDir.value = order === 'ascending' ? 'ASC' : 'DESC'
  }
  pageNo.value = 1
  void loadAuditLogs()
}

function handlePrevPage() {
  if (pageNo.value <= 1) return
  pageNo.value -= 1
  void loadAuditLogs()
}

function handleNextPage() {
  if (!hasNext.value) return
  pageNo.value += 1
  void loadAuditLogs()
}

function handleSizeChange(size: number) {
  pageSize.value = size
  pageNo.value = 1
  void loadAuditLogs()
}

function handleJumpPage(page: number) {
  pageNo.value = page
  void loadAuditLogs()
}

async function loadCount() {
  if (countLoading.value) return
  countLoading.value = true
  try {
    const result = await listAuditLogs(buildQuery(1, 1, true))
    count.value = result.total ?? 0
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '查询总条数失败，请稍后重试')
  } finally {
    countLoading.value = false
  }
}

async function loadAuditLogs() {
  loading.value = true
  try {
    const result = await listAuditLogs(buildQuery(pageNo.value, pageSize.value, false))
    items.value = result.items ?? []
    count.value = null
  } catch (error) {
    items.value = []
    count.value = null
    ElMessage.error(error instanceof ApiError ? error.message : '加载操作日志失败，请稍后重试')
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  void loadAuditLogs()
})
</script>

<template>
  <div class="audit-log-page document-page">
    <PageHeader title="操作日志" subtitle="查看租户后台与分销商端的登录、写操作、PII 解密与数据导出审计记录" />

    <DocumentFilterBar
      :time-field-options="TIME_FIELD_OPTIONS"
      default-time-field="createdAt"
      :sort-by="sortBy"
      :sort-dir="sortDir"
      :loading="loading"
      @search="handleSearch"
      @reset="handleReset"
    >
      <div class="filter-field">
        <span class="filter-caption">操作人 ID</span>
        <el-input-number
          v-model="filters.operatorId"
          :min="1"
          :precision="0"
          :controls="false"
          placeholder="操作人 ID"
          class="filter-number"
        />
      </div>
      <div class="filter-field">
        <span class="filter-caption">渠道</span>
        <el-select v-model="filters.channel" clearable placeholder="全部渠道" class="filter-select">
          <el-option v-for="item in CHANNEL_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
      </div>
      <div class="filter-field">
        <span class="filter-caption">动作</span>
        <el-input
          v-model="filters.action"
          clearable
          placeholder="如 TENANT_LOGIN"
          class="filter-input"
          @keyup.enter="handleSearch({ timeField: 'createdAt', from, to, sortBy, sortDir })"
        />
      </div>
      <div class="filter-field">
        <span class="filter-caption">结果</span>
        <el-select v-model="filters.result" clearable placeholder="全部结果" class="filter-select">
          <el-option v-for="item in RESULT_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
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
        <el-table-column prop="createdAt" label="操作时间" width="170" sortable="custom">
          <template #default="{ row }">
            <span class="tabular-nums">{{ formatDateTime(row.createdAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="channel" label="渠道" width="110">
          <template #default="{ row }">{{ channelLabel(row.channel) }}</template>
        </el-table-column>
        <el-table-column prop="operatorId" label="操作人 ID" width="110">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.operatorId ?? '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="action" label="动作" width="220" show-overflow-tooltip />
        <el-table-column prop="targetType" label="对象类型" width="140" />
        <el-table-column prop="targetId" label="对象 ID" width="150" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.targetId || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="result" label="结果" width="90">
          <template #default="{ row }">
            <StatusBadge :tone="resultMeta(row.result).tone" :label="resultMeta(row.result).label" />
          </template>
        </el-table-column>
        <el-table-column prop="clientIp" label="客户端 IP" width="140">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.clientIp || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="detail" label="详情" min-width="260" show-overflow-tooltip>
          <template #default="{ row }">{{ row.detail || '-' }}</template>
        </el-table-column>
        <el-table-column prop="traceId" label="TraceId" width="240" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.traceId || '-' }}</span>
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
  </div>
</template>

<style scoped>
.audit-log-page {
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

.filter-field {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.filter-caption {
  color: #6e6e73;
  font-size: 12px;
  font-weight: 500;
  line-height: 18px;
}

.filter-input {
  width: 170px;
}

.filter-number {
  width: 130px;
}

.filter-select {
  width: 130px;
}
</style>
