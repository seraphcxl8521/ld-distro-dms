<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { TableColumnsType } from 'ant-design-vue'
import MoneyText from '@/components/MoneyText.vue'
import PiiPlaintextButton from '@/components/PiiPlaintextButton.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import DistributorSubtreePanel from './DistributorSubtreePanel.vue'
import type { EntityId } from '@/api/types'
import {
  distributorStatusMeta,
  fetchDistributorDetail,
  fetchDistributorPlainMobile,
  fetchDistributorReparentLogs,
  fetchDistributorTierLogs,
  type DistributorDetail,
  type ReparentLog,
  type SubtreeNode,
  type TierChangeLog,
} from '@/api/distributorDetail'

interface Props {
  /** 抽屉是否打开 */
  open: boolean
  /** 当前查看的分销商 ID；为空时展示空态 */
  distributorId?: EntityId | null
}

interface BreadcrumbItem {
  id: EntityId
  label: string
}

type DetailTabKey = 'basic' | 'subtree' | 'logs'
type LogTypeKey = 'tier' | 'reparent'

const props = withDefaults(defineProps<Props>(), {
  distributorId: null,
})

const emit = defineEmits<{
  close: []
}>()

const DRAWER_WIDTH = 760
const LOG_PAGE_SIZE = 10
const TIER_LABEL: Record<string, string> = { AUTO_UPGRADE: '自动晋升', MANUAL_ADJUST: '人工调级' }

const activeTab = ref<DetailTabKey>('basic')
const logType = ref<LogTypeKey>('tier')

const currentId = ref<EntityId | null>(null)
const trail = ref<BreadcrumbItem[]>([])

const detail = ref<DistributorDetail | null>(null)
const detailLoading = ref(false)
const detailError = ref('')

const tierLogs = ref<TierChangeLog[]>([])
const reparentLogs = ref<ReparentLog[]>([])
const logsLoading = ref(false)
const logsError = ref('')
const tierPage = ref(1)
const reparentPage = ref(1)

let detailSeq = 0
let logsSeq = 0

function errorMessage(err: unknown, fallback: string): string {
  return err instanceof Error && err.message ? err.message : fallback
}

function nodeLabel(d: Pick<DistributorDetail, 'nickname' | 'distributorNo'>): string {
  return d.nickname || d.distributorNo || '分销商'
}

async function loadDetail(id: EntityId) {
  const seq = ++detailSeq
  detailLoading.value = true
  detailError.value = ''
  try {
    const data = await fetchDistributorDetail(id)
    if (seq !== detailSeq) return
    detail.value = data
    const label = nodeLabel(data)
    const trailIndex = trail.value.findIndex((item) => item.id === data.id)
    if (trailIndex >= 0) {
      trail.value[trailIndex] = { id: data.id, label }
    } else {
      trail.value = [{ id: data.id, label }]
    }
  } catch (err) {
    if (seq !== detailSeq) return
    detail.value = null
    detailError.value = errorMessage(err, '加载分销商详情失败')
  } finally {
    if (seq === detailSeq) detailLoading.value = false
  }
}

async function loadLogs(id: EntityId) {
  const seq = ++logsSeq
  logsLoading.value = true
  logsError.value = ''
  try {
    const [tier, reparent] = await Promise.all([
      fetchDistributorTierLogs(id),
      fetchDistributorReparentLogs(id),
    ])
    if (seq !== logsSeq) return
    tierLogs.value = Array.isArray(tier) ? tier : []
    reparentLogs.value = Array.isArray(reparent) ? reparent : []
    tierPage.value = 1
    reparentPage.value = 1
  } catch (err) {
    if (seq !== logsSeq) return
    tierLogs.value = []
    reparentLogs.value = []
    logsError.value = errorMessage(err, '加载变更日志失败')
  } finally {
    if (seq === logsSeq) logsLoading.value = false
  }
}

/** 重置抽屉内全部状态；递增序号丢弃迟到响应，并丢弃以强制销毁 PII 组件内存明文 */
function resetState() {
  detailSeq += 1
  logsSeq += 1
  currentId.value = null
  trail.value = []
  detail.value = null
  detailLoading.value = false
  detailError.value = ''
  tierLogs.value = []
  reparentLogs.value = []
  logsLoading.value = false
  logsError.value = ''
  tierPage.value = 1
  reparentPage.value = 1
}

function startWatch(id: EntityId) {
  resetState()
  currentId.value = id
  void loadDetail(id)
  void loadLogs(id)
}

function refreshLogs() {
  if (currentId.value !== null) void loadLogs(currentId.value)
}

function retryDetail() {
  if (currentId.value !== null) void loadDetail(currentId.value)
}

/** 点击子树节点：在当前抽屉内切换查看目标分销商，并压入面包屑栈 */
function handleSubtreeSelect(node: SubtreeNode) {
  if (currentId.value === null) return
  const nextTrail: BreadcrumbItem[] = [
    ...trail.value,
    { id: node.id, label: node.nickname || node.distributorNo || `#${node.id}` },
  ]
  resetState()
  currentId.value = node.id
  trail.value = nextTrail
  activeTab.value = 'basic'
  void loadDetail(node.id)
  void loadLogs(node.id)
}

function handleTrailClick(index: number) {
  const target = trail.value[index]
  if (!target || index === trail.value.length - 1) return
  const nextTrail = trail.value.slice(0, index + 1)
  resetState()
  currentId.value = target.id
  trail.value = nextTrail
  void loadDetail(target.id)
  void loadLogs(target.id)
}

function handleClose() {
  resetState()
  emit('close')
}

watch(
  () => [props.open, props.distributorId] as const,
  ([open, id]) => {
    if (!open) {
      resetState()
      return
    }
    if (id !== null && id !== undefined) {
      startWatch(id)
    } else {
      resetState()
    }
  },
  { immediate: true },
)

const drawerTitle = computed(() => {
  if (detail.value) return `${nodeLabel(detail.value)} · 分销商详情`
  return currentId.value !== null ? `分销商 #${currentId.value}` : '分销商详情'
})

const statusMeta = computed(() => (detail.value ? distributorStatusMeta(detail.value.status) : null))

const plainMobileFetcher = computed(() => {
  const id = currentId.value ?? detail.value?.id
  return async () => {
    if (id === null || id === undefined) return ''
    const result = await fetchDistributorPlainMobile(id)
    return result.mobile
  }
})

const tierPaged = computed(() => {
  const start = (tierPage.value - 1) * LOG_PAGE_SIZE
  return tierLogs.value.slice(start, start + LOG_PAGE_SIZE)
})

const reparentPaged = computed(() => {
  const start = (reparentPage.value - 1) * LOG_PAGE_SIZE
  return reparentLogs.value.slice(start, start + LOG_PAGE_SIZE)
})

const tierPagination = computed(() => ({
  current: tierPage.value,
  pageSize: LOG_PAGE_SIZE,
  total: tierLogs.value.length,
  showSizeChanger: false,
  size: 'small' as const,
  onChange: (page: number) => {
    tierPage.value = page
  },
}))

const reparentPagination = computed(() => ({
  current: reparentPage.value,
  pageSize: LOG_PAGE_SIZE,
  total: reparentLogs.value.length,
  showSizeChanger: false,
  size: 'small' as const,
  onChange: (page: number) => {
    reparentPage.value = page
  },
}))

const tierColumns: TableColumnsType<TierChangeLog> = [
  { title: '变更时间', dataIndex: 'createdAt', key: 'createdAt', width: 170 },
  { title: '变更类型', dataIndex: 'changeType', key: 'changeType', width: 100 },
  { title: '原等级', dataIndex: 'oldTierId', key: 'oldTierId', width: 90 },
  { title: '新等级', dataIndex: 'newTierId', key: 'newTierId', width: 90 },
  { title: '触发订单', dataIndex: 'triggerOrderId', key: 'triggerOrderId', width: 150 },
  { title: '原因', dataIndex: 'reason', key: 'reason', ellipsis: true },
  { title: '操作人', dataIndex: 'operatorId', key: 'operatorId', width: 100 },
]

const reparentColumns: TableColumnsType<ReparentLog> = [
  { title: '移线时间', dataIndex: 'createdAt', key: 'createdAt', width: 170 },
  { title: '原上级 ID', dataIndex: 'oldParentId', key: 'oldParentId', width: 110 },
  { title: '新上级 ID', dataIndex: 'newParentId', key: 'newParentId', width: 110 },
  { title: '影响子节点数', dataIndex: 'affectedSubtreeCount', key: 'affectedSubtreeCount', width: 110 },
  { title: '原因', dataIndex: 'reason', key: 'reason', ellipsis: true },
  { title: '操作人', dataIndex: 'operatorId', key: 'operatorId', width: 100 },
]

function formatTime(value?: string | null): string {
  return value ? value.replace('T', ' ').slice(0, 19) : '-'
}

function formatId(value?: number | null): string {
  return value === null || value === undefined ? '-' : String(value)
}

function formatParent(value?: EntityId | null): string {
  if (value === null || value === undefined) return '-'
  return Number(value) === 0 ? '根节点（0）' : String(value)
}

function formatTierLevel(value?: number | null): string {
  return value === null || value === undefined ? '-' : `等级 ${value}`
}

function formatTierChangeType(value?: string | null): string {
  if (!value) return '-'
  return TIER_LABEL[value] ?? value
}
</script>

<template>
  <a-drawer
    :open="props.open"
    :width="DRAWER_WIDTH"
    placement="right"
    destroy-on-close
    :title="drawerTitle"
    @close="handleClose"
  >
    <template #extra>
      <StatusBadge v-if="statusMeta" :tone="statusMeta.tone" :label="statusMeta.label" />
    </template>

    <div v-if="!props.open" class="drawer-body" />
    <div v-else-if="props.distributorId === null || props.distributorId === undefined" class="drawer-body">
      <a-empty description="请选择需要查看的分销商" />
    </div>
    <div v-else class="drawer-body">
      <div v-if="trail.length > 0" class="trail-bar">
        <a-breadcrumb class="trail">
          <a-breadcrumb-item v-for="(item, index) in trail" :key="item.id">
            <a-button
              v-if="index < trail.length - 1"
              type="link"
              size="small"
              class="trail-link"
              @click="handleTrailClick(index)"
            >
              {{ item.label }}
            </a-button>
            <span v-else class="trail-current">{{ item.label }}</span>
          </a-breadcrumb-item>
        </a-breadcrumb>
        <a-button
          v-if="trail.length > 1"
          type="link"
          size="small"
          class="trail-back"
          @click="handleTrailClick(trail.length - 2)"
        >
          ← 返回上一节点
        </a-button>
      </div>

      <a-tabs v-model:active-key="activeTab" class="detail-tabs">
        <a-tab-pane key="basic" tab="基本信息">
          <div class="pane">
            <a-alert v-if="detailError" type="error" show-icon :message="detailError" class="pane-alert">
              <template #action>
                <a-button size="small" @click="retryDetail">重试</a-button>
              </template>
            </a-alert>
            <div v-if="detailLoading" class="pane-state"><a-spin /></div>
            <a-empty v-else-if="!detail" description="暂无分销商信息" />
            <a-descriptions v-else :column="2" bordered size="small" class="detail-descriptions">
              <a-descriptions-item label="分销商 ID">
                <span class="tabular-nums">{{ detail.id }}</span>
              </a-descriptions-item>
              <a-descriptions-item label="分销商编号">
                <span class="tabular-nums">{{ detail.distributorNo || '-' }}</span>
              </a-descriptions-item>
              <a-descriptions-item label="昵称">{{ detail.nickname || '-' }}</a-descriptions-item>
              <a-descriptions-item label="状态">
                <StatusBadge
                  :tone="distributorStatusMeta(detail.status).tone"
                  :label="distributorStatusMeta(detail.status).label"
                />
              </a-descriptions-item>
              <a-descriptions-item label="手机号" :span="2">
                <PiiPlaintextButton
                  :key="`${currentId}-${detail.mobileMasked}`"
                  :masked-value="detail.mobileMasked || '-'"
                  :fetcher="plainMobileFetcher"
                />
              </a-descriptions-item>
              <a-descriptions-item label="邀请码">
                <span class="tabular-nums">{{ detail.inviteCode || '-' }}</span>
              </a-descriptions-item>
              <a-descriptions-item label="当前等级">
                {{ formatTierLevel(detail.tierLevel) }}
                <span v-if="detail.tierId !== null && detail.tierId !== undefined" class="muted">
                  （ID {{ detail.tierId }}）
                </span>
              </a-descriptions-item>
              <a-descriptions-item label="上级分销商">
                {{ formatParent(detail.parentId) }}
              </a-descriptions-item>
              <a-descriptions-item label="层级深度">
                <span class="tabular-nums">{{ formatId(detail.depth) }}</span>
              </a-descriptions-item>
              <a-descriptions-item label="已结算销售额">
                <MoneyText :cents="detail.settledSalesAmount" />
              </a-descriptions-item>
              <a-descriptions-item label="已结算订单数">
                <span class="tabular-nums">{{ formatId(detail.settledOrderCount) }}</span>
              </a-descriptions-item>
              <a-descriptions-item label="直推有效分销商数">
                <span class="tabular-nums">{{ formatId(detail.directActiveCount) }}</span>
              </a-descriptions-item>
              <a-descriptions-item label="上级链">
                <span class="path-text tabular-nums">{{ detail.ancestorPath || '-' }}</span>
              </a-descriptions-item>
              <a-descriptions-item label="创建时间">
                <span class="tabular-nums">{{ formatTime(detail.createdAt) }}</span>
              </a-descriptions-item>
              <a-descriptions-item label="更新时间">
                <span class="tabular-nums">{{ formatTime(detail.updatedAt) }}</span>
              </a-descriptions-item>
            </a-descriptions>
          </div>
        </a-tab-pane>

        <a-tab-pane key="subtree" tab="下级子树">
          <div class="pane">
            <DistributorSubtreePanel
              v-if="currentId !== null"
              :distributor-id="currentId"
              @select="handleSubtreeSelect"
            />
          </div>
        </a-tab-pane>

        <a-tab-pane key="logs" tab="变更日志">
          <div class="pane">
            <div class="logs-toolbar">
              <a-segmented
                v-model:value="logType"
                :options="[
                  { label: `调级日志（${tierLogs.length}）`, value: 'tier' },
                  { label: `移线日志（${reparentLogs.length}）`, value: 'reparent' },
                ]"
              />
              <a-button size="small" :loading="logsLoading" @click="refreshLogs">刷新</a-button>
            </div>
            <a-alert v-if="logsError" type="error" show-icon :message="logsError" class="pane-alert">
              <template #action>
                <a-button size="small" @click="refreshLogs">重试</a-button>
              </template>
            </a-alert>

            <a-table
              v-if="logType === 'tier'"
              class="apple-table"
              size="small"
              row-key="id"
              :columns="tierColumns"
              :data-source="tierPaged"
              :loading="logsLoading"
              :pagination="tierPagination"
              :locale="{ emptyText: '暂无调级日志' }"
            >
              <template #bodyCell="{ column, record }">
                <template v-if="column.key === 'createdAt'">
                  <span class="tabular-nums">{{ formatTime(record.createdAt) }}</span>
                </template>
                <template v-else-if="column.key === 'changeType'">
                  <StatusBadge
                    :tone="record.changeType === 'MANUAL_ADJUST' ? 'info' : 'success'"
                    :label="formatTierChangeType(record.changeType)"
                  />
                </template>
                <template v-else-if="column.key === 'oldTierId' || column.key === 'newTierId'">
                  <span class="tabular-nums">{{ formatId(record[column.key]) }}</span>
                </template>
                <template v-else-if="column.key === 'triggerOrderId'">
                  <span class="tabular-nums">{{ formatId(record.triggerOrderId) }}</span>
                </template>
                <template v-else-if="column.key === 'operatorId'">
                  <span class="tabular-nums">{{ formatId(record.operatorId) }}</span>
                </template>
                <template v-else-if="column.key === 'reason'">
                  {{ record.reason || '-' }}
                </template>
              </template>
            </a-table>

            <a-table
              v-else
              class="apple-table"
              size="small"
              row-key="id"
              :columns="reparentColumns"
              :data-source="reparentPaged"
              :loading="logsLoading"
              :pagination="reparentPagination"
              :locale="{ emptyText: '暂无移线日志' }"
            >
              <template #bodyCell="{ column, record }">
                <template v-if="column.key === 'createdAt'">
                  <span class="tabular-nums">{{ formatTime(record.createdAt) }}</span>
                </template>
                <template v-else-if="column.key === 'oldParentId' || column.key === 'newParentId'">
                  <span class="tabular-nums">{{ formatParent(record[column.key]) }}</span>
                </template>
                <template v-else-if="column.key === 'affectedSubtreeCount'">
                  <span class="tabular-nums">{{ formatId(record.affectedSubtreeCount) }}</span>
                </template>
                <template v-else-if="column.key === 'operatorId'">
                  <span class="tabular-nums">{{ formatId(record.operatorId) }}</span>
                </template>
                <template v-else-if="column.key === 'reason'">
                  {{ record.reason || '-' }}
                </template>
              </template>
            </a-table>
          </div>
        </a-tab-pane>
      </a-tabs>
    </div>
  </a-drawer>
</template>

<style scoped>
.drawer-body {
  min-height: 200px;
}

.trail-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 4px 8px;
  margin-bottom: 8px;
}

.trail {
  min-width: 0;
}

.trail-back {
  padding: 0 4px;
  font-size: 12px;
}

.trail-link {
  height: 22px;
  padding: 0 4px;
  font-size: 13px;
}

.trail-current {
  color: var(--apple-text);
  font-weight: 500;
}

.pane {
  min-height: 120px;
}

.pane-alert {
  margin-bottom: 12px;
}

.pane-state {
  display: flex;
  justify-content: center;
  padding: 32px 0;
}

.detail-descriptions :deep(.ant-descriptions-item-label) {
  width: 140px;
  color: var(--apple-text-secondary);
}

.muted {
  color: var(--apple-text-tertiary);
  font-size: 12px;
}

.path-text {
  word-break: break-all;
}

.logs-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 12px;
}
</style>
