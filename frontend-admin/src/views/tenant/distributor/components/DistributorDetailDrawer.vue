<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { Loading } from '@element-plus/icons-vue'
import MoneyText from '@/components/MoneyText.vue'
import PiiPlaintextButton from '@/components/PiiPlaintextButton.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import DistributorSubtreePanel from './DistributorSubtreePanel.vue'
import type { EntityId } from '@/api/types'
import {
  appendTrailNode,
  applyDetailToTrail,
  truncateTrailTo,
  type DistributorTrailItem,
} from '@/utils/distributorTrail'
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

type DetailTabKey = 'basic' | 'subtree' | 'logs'
type LogTypeKey = 'tier' | 'reparent'

const props = withDefaults(defineProps<Props>(), {
  distributorId: null,
})

const emit = defineEmits<{
  close: []
}>()

const DRAWER_WIDTH = '760px'
const LOG_PAGE_SIZE = 10
const TIER_LABEL: Record<string, string> = { AUTO_UPGRADE: '自动晋升', MANUAL_ADJUST: '人工调级' }

const activeTab = ref<DetailTabKey>('basic')
const logType = ref<LogTypeKey>('tier')

const currentId = ref<EntityId | null>(null)
const trail = ref<DistributorTrailItem[]>([])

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
    trail.value = applyDetailToTrail(trail.value, data)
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
  const nextTrail = appendTrailNode(trail.value, node)
  resetState()
  currentId.value = node.id
  trail.value = nextTrail
  activeTab.value = 'basic'
  void loadDetail(node.id)
  void loadLogs(node.id)
}

function handleTrailClick(index: number) {
  const nextTrail = truncateTrailTo(trail.value, index)
  if (!nextTrail) return
  const target = nextTrail[nextTrail.length - 1]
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

const logTypeOptions = computed(() => [
  { label: `调级日志（${tierLogs.value.length}）`, value: 'tier' },
  { label: `移线日志（${reparentLogs.value.length}）`, value: 'reparent' },
])

const trailItems = computed(() =>
  trail.value.map((item, index) => ({ key: `${item.id}-${index}`, item, index })),
)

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
  <el-drawer
    :model-value="props.open"
    :size="DRAWER_WIDTH"
    direction="rtl"
    destroy-on-close
    :title="drawerTitle"
    @close="handleClose"
  >
    <template #header="{ titleId, titleClass }">
      <div class="drawer-head">
        <span :id="titleId" :class="titleClass" role="heading">{{ drawerTitle }}</span>
        <StatusBadge v-if="statusMeta" :tone="statusMeta.tone" :label="statusMeta.label" />
      </div>
    </template>

    <div v-if="!props.open" class="drawer-body" />
    <div v-else-if="props.distributorId === null || props.distributorId === undefined" class="drawer-body">
      <el-empty description="请选择需要查看的分销商" />
    </div>
    <div v-else class="drawer-body">
      <div v-if="trail.length > 0" class="trail-bar">
        <el-breadcrumb class="trail" separator="/">
          <el-breadcrumb-item v-for="{ key, item, index } in trailItems" :key="key">
            <el-button
              v-if="index < trail.length - 1"
              type="primary"
              link
              size="small"
              class="trail-link"
              @click="handleTrailClick(index)"
            >
              {{ item.label }}
            </el-button>
            <span v-else class="trail-current">{{ item.label }}</span>
          </el-breadcrumb-item>
        </el-breadcrumb>
        <el-button
          v-if="trail.length > 1"
          type="primary"
          link
          size="small"
          class="trail-back"
          @click="handleTrailClick(trail.length - 2)"
        >
          ← 返回上一节点
        </el-button>
      </div>

      <el-tabs v-model="activeTab" class="detail-tabs">
        <el-tab-pane name="basic" label="基本信息">
          <div class="pane">
            <el-alert
              v-if="detailError"
              type="error"
              show-icon
              :closable="false"
              :title="detailError"
              class="pane-alert"
            >
              <el-button size="small" @click="retryDetail">重试</el-button>
            </el-alert>
            <div v-if="detailLoading" class="pane-state">
              <el-icon class="is-loading pane-spin"><Loading /></el-icon>
            </div>
            <el-empty v-else-if="!detail" description="暂无分销商信息" />
            <el-descriptions
              v-else
              :column="2"
              border
              size="small"
              class="detail-descriptions"
            >
              <el-descriptions-item label="分销商 ID">
                <span class="tabular-nums">{{ detail.id }}</span>
              </el-descriptions-item>
              <el-descriptions-item label="分销商编号">
                <span class="tabular-nums">{{ detail.distributorNo || '-' }}</span>
              </el-descriptions-item>
              <el-descriptions-item label="昵称">{{ detail.nickname || '-' }}</el-descriptions-item>
              <el-descriptions-item label="状态">
                <StatusBadge
                  :tone="distributorStatusMeta(detail.status).tone"
                  :label="distributorStatusMeta(detail.status).label"
                />
              </el-descriptions-item>
              <el-descriptions-item label="手机号" :span="2">
                <PiiPlaintextButton
                  :key="`${currentId}-${detail.mobileMasked}`"
                  :masked-value="detail.mobileMasked || '-'"
                  :fetcher="plainMobileFetcher"
                />
              </el-descriptions-item>
              <el-descriptions-item label="邀请码">
                <span class="tabular-nums">{{ detail.inviteCode || '-' }}</span>
              </el-descriptions-item>
              <el-descriptions-item label="当前等级">
                {{ formatTierLevel(detail.tierLevel) }}
                <span v-if="detail.tierId !== null && detail.tierId !== undefined" class="muted">
                  （ID {{ detail.tierId }}）
                </span>
              </el-descriptions-item>
              <el-descriptions-item label="上级分销商">
                {{ formatParent(detail.parentId) }}
              </el-descriptions-item>
              <el-descriptions-item label="层级深度">
                <span class="tabular-nums">{{ formatId(detail.depth) }}</span>
              </el-descriptions-item>
              <el-descriptions-item label="已结算销售额">
                <MoneyText :cents="detail.settledSalesAmount" />
              </el-descriptions-item>
              <el-descriptions-item label="已结算订单数">
                <span class="tabular-nums">{{ formatId(detail.settledOrderCount) }}</span>
              </el-descriptions-item>
              <el-descriptions-item label="直推有效分销商数">
                <span class="tabular-nums">{{ formatId(detail.directActiveCount) }}</span>
              </el-descriptions-item>
              <el-descriptions-item label="上级链">
                <span class="path-text tabular-nums">{{ detail.ancestorPath || '-' }}</span>
              </el-descriptions-item>
              <el-descriptions-item label="创建时间">
                <span class="tabular-nums">{{ formatTime(detail.createdAt) }}</span>
              </el-descriptions-item>
              <el-descriptions-item label="更新时间">
                <span class="tabular-nums">{{ formatTime(detail.updatedAt) }}</span>
              </el-descriptions-item>
            </el-descriptions>
          </div>
        </el-tab-pane>

        <el-tab-pane name="subtree" label="下级子树" lazy>
          <div class="pane">
            <DistributorSubtreePanel
              v-if="currentId !== null"
              :distributor-id="currentId"
              @select="handleSubtreeSelect"
            />
          </div>
        </el-tab-pane>

        <el-tab-pane name="logs" label="变更日志" lazy>
          <div class="pane">
            <div class="logs-toolbar">
              <el-segmented v-model="logType" :options="logTypeOptions" />
              <el-button size="small" :loading="logsLoading" @click="refreshLogs">刷新</el-button>
            </div>
            <el-alert
              v-if="logsError"
              type="error"
              show-icon
              :closable="false"
              :title="logsError"
              class="pane-alert"
            >
              <el-button size="small" @click="refreshLogs">重试</el-button>
            </el-alert>

            <el-table
              v-if="logType === 'tier'"
              v-loading="logsLoading"
              class="apple-table"
              size="small"
              row-key="id"
              :data="tierPaged"
            >
              <el-table-column label="变更时间" width="170">
                <template #default="{ row }">
                  <span class="tabular-nums">{{ formatTime(row.createdAt) }}</span>
                </template>
              </el-table-column>
              <el-table-column label="变更类型" width="100">
                <template #default="{ row }">
                  <StatusBadge
                    :tone="row.changeType === 'MANUAL_ADJUST' ? 'info' : 'success'"
                    :label="formatTierChangeType(row.changeType)"
                  />
                </template>
              </el-table-column>
              <el-table-column label="原等级" width="90">
                <template #default="{ row }">
                  <span class="tabular-nums">{{ formatId(row.oldTierId) }}</span>
                </template>
              </el-table-column>
              <el-table-column label="新等级" width="90">
                <template #default="{ row }">
                  <span class="tabular-nums">{{ formatId(row.newTierId) }}</span>
                </template>
              </el-table-column>
              <el-table-column label="触发订单" width="150">
                <template #default="{ row }">
                  <span class="tabular-nums">{{ formatId(row.triggerOrderId) }}</span>
                </template>
              </el-table-column>
              <el-table-column label="原因" min-width="120" show-overflow-tooltip>
                <template #default="{ row }">{{ row.reason || '-' }}</template>
              </el-table-column>
              <el-table-column label="操作人" width="100">
                <template #default="{ row }">
                  <span class="tabular-nums">{{ formatId(row.operatorId) }}</span>
                </template>
              </el-table-column>
              <template #empty>暂无调级日志</template>
            </el-table>

            <el-table
              v-else
              v-loading="logsLoading"
              class="apple-table"
              size="small"
              row-key="id"
              :data="reparentPaged"
            >
              <el-table-column label="移线时间" width="170">
                <template #default="{ row }">
                  <span class="tabular-nums">{{ formatTime(row.createdAt) }}</span>
                </template>
              </el-table-column>
              <el-table-column label="原上级 ID" width="110">
                <template #default="{ row }">
                  <span class="tabular-nums">{{ formatParent(row.oldParentId) }}</span>
                </template>
              </el-table-column>
              <el-table-column label="新上级 ID" width="110">
                <template #default="{ row }">
                  <span class="tabular-nums">{{ formatParent(row.newParentId) }}</span>
                </template>
              </el-table-column>
              <el-table-column label="影响子节点数" width="110">
                <template #default="{ row }">
                  <span class="tabular-nums">{{ formatId(row.affectedSubtreeCount) }}</span>
                </template>
              </el-table-column>
              <el-table-column label="原因" min-width="120" show-overflow-tooltip>
                <template #default="{ row }">{{ row.reason || '-' }}</template>
              </el-table-column>
              <el-table-column label="操作人" width="100">
                <template #default="{ row }">
                  <span class="tabular-nums">{{ formatId(row.operatorId) }}</span>
                </template>
              </el-table-column>
              <template #empty>暂无移线日志</template>
            </el-table>

            <el-pagination
              v-if="logType === 'tier' && tierLogs.length > 0"
              class="logs-pagination"
              size="small"
              :current-page="tierPage"
              :page-size="LOG_PAGE_SIZE"
              :total="tierLogs.length"
              layout="total, prev, pager, next"
              @update:current-page="tierPage = $event"
            />
            <el-pagination
              v-if="logType === 'reparent' && reparentLogs.length > 0"
              class="logs-pagination"
              size="small"
              :current-page="reparentPage"
              :page-size="LOG_PAGE_SIZE"
              :total="reparentLogs.length"
              layout="total, prev, pager, next"
              @update:current-page="reparentPage = $event"
            />
          </div>
        </el-tab-pane>
      </el-tabs>
    </div>
  </el-drawer>
</template>

<style scoped>
.drawer-body {
  min-height: 200px;
}

.drawer-head {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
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

.pane-spin {
  font-size: 24px;
  color: var(--apple-text-tertiary);
}

.detail-descriptions :deep(.el-descriptions__label) {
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

.logs-pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 10px;
}
</style>
