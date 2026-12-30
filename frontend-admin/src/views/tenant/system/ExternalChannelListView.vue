<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Plus, Refresh } from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import DangerConfirmModal from '@/components/DangerConfirmModal.vue'
import ChannelFormDrawer from './components/ChannelFormDrawer.vue'
import OneTimeSecretModal from './components/OneTimeSecretModal.vue'
import { ApiError } from '@/api/http'
import {
  CHANNEL_TYPE_OPTIONS,
  deleteChannel,
  listChannels,
  rotateChannelSecret,
  updateChannelStatus,
  type ChannelConfigView,
  type ChannelSecretCreatedView,
  type ChannelStatus,
  type ChannelType,
} from '@/api/systemConfig'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import { hasPermission } from '@/utils/permission'
import type { EntityId } from '@/api/types'

const CHANNEL_TYPE_LABEL: Record<ChannelType, string> = {
  MALL_WEBHOOK: '商城回调',
  PAYOUT_WECHAT: '微信打款',
  PAYOUT_ALIPAY: '支付宝打款',
  PAYOUT_BANK: '银行卡打款',
}

const STATUS_OPTIONS: { value: ChannelStatus; label: string }[] = [
  { value: 'ACTIVE', label: '启用' },
  { value: 'INACTIVE', label: '停用' },
]

const tenantAuth = useTenantAuthStore()
const canWrite = computed(() => hasPermission(tenantAuth.permissions, 'tenant:setting:write'))

const filterChannelType = ref<ChannelType | undefined>(undefined)
const filterStatus = ref<ChannelStatus | undefined>(undefined)

const loading = ref(false)
const loadError = ref('')
const channels = ref<ChannelConfigView[]>([])
const rowLoadingId = ref<EntityId | null>(null)

function formatDateTime(value: string | null | undefined): string {
  if (!value) return '-'
  return value.replace('T', ' ').slice(0, 19)
}

async function loadChannels() {
  loading.value = true
  loadError.value = ''
  try {
    channels.value = await listChannels({
      channelType: filterChannelType.value,
      status: filterStatus.value,
    })
  } catch (error) {
    loadError.value = error instanceof ApiError ? error.message : '加载外部渠道失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

function handleResetFilters() {
  filterChannelType.value = undefined
  filterStatus.value = undefined
  void loadChannels()
}

// 抽屉：新建 / 编辑
const drawerOpen = ref(false)
const editingChannel = ref<ChannelConfigView | null>(null)

function openCreateDrawer() {
  editingChannel.value = null
  drawerOpen.value = true
}

function openEditDrawer(record: ChannelConfigView) {
  editingChannel.value = record
  drawerOpen.value = true
}

// 一次性密钥弹窗：明文只保存在本组件内存变量，关闭即清空
const secretModalOpen = ref(false)
const oneTimeSecret = ref<string | null>(null)
const secretChannelCode = ref('')
const secretAppKey = ref('')

function showOneTimeSecret(result: ChannelSecretCreatedView) {
  if (!result.plainSecret) return
  oneTimeSecret.value = result.plainSecret
  secretChannelCode.value = result.channel.channelCode
  secretAppKey.value = result.channel.appKey ?? ''
  secretModalOpen.value = true
}

function clearOneTimeSecret() {
  oneTimeSecret.value = null
  secretChannelCode.value = ''
  secretAppKey.value = ''
}

function handleDrawerCreated(result: ChannelSecretCreatedView) {
  showOneTimeSecret(result)
  void loadChannels()
}

function handleDrawerUpdated() {
  void loadChannels()
}

// 启停
const statusConfirmOpen = ref(false)
const statusTarget = ref<ChannelConfigView | null>(null)

function askToggleStatus(record: ChannelConfigView) {
  statusTarget.value = record
  statusConfirmOpen.value = true
}

async function handleStatusConfirm() {
  const target = statusTarget.value
  if (!target) return
  const nextStatus: ChannelStatus = target.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE'
  rowLoadingId.value = target.id
  try {
    await updateChannelStatus(target.id, nextStatus)
    ElMessage.success(nextStatus === 'ACTIVE' ? '渠道已启用' : '渠道已停用')
    statusConfirmOpen.value = false
    statusTarget.value = null
    await loadChannels()
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '更新渠道状态失败，请稍后重试')
  } finally {
    rowLoadingId.value = null
  }
}

// 删除
const deleteOpen = ref(false)
const deleteTarget = ref<ChannelConfigView | null>(null)
const deleteLoading = ref(false)

function askDelete(record: ChannelConfigView) {
  deleteTarget.value = record
  deleteOpen.value = true
}

async function handleDeleteConfirm() {
  const target = deleteTarget.value
  if (!target || deleteLoading.value) return
  deleteLoading.value = true
  try {
    await deleteChannel(target.id)
    ElMessage.success('外部渠道已删除')
    deleteOpen.value = false
    deleteTarget.value = null
    await loadChannels()
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '删除外部渠道失败，请稍后重试')
  } finally {
    deleteLoading.value = false
  }
}

// 密钥轮换（仅商城回调渠道）
const rotateOpen = ref(false)
const rotateTarget = ref<ChannelConfigView | null>(null)
const rotateLoading = ref(false)

function askRotate(record: ChannelConfigView) {
  rotateTarget.value = record
  rotateOpen.value = true
}

async function handleRotateConfirm() {
  const target = rotateTarget.value
  if (!target || rotateLoading.value) return
  rotateLoading.value = true
  try {
    const result = await rotateChannelSecret(target.id)
    rotateOpen.value = false
    rotateTarget.value = null
    ElMessage.success('密钥已轮换，请立即保存新密钥')
    showOneTimeSecret(result)
    await loadChannels()
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '密钥轮换失败，请稍后重试')
  } finally {
    rotateLoading.value = false
  }
}

const deleteSummary = computed(() => {
  const target = deleteTarget.value
  if (!target) return []
  return [
    { label: '渠道编码', value: target.channelCode, tone: 'danger' as const },
    { label: '渠道类型', value: CHANNEL_TYPE_LABEL[target.channelType] },
    { label: '当前状态', value: target.status === 'ACTIVE' ? '启用' : '停用' },
  ]
})

const rotateSummary = computed(() => {
  const target = rotateTarget.value
  if (!target) return []
  return [
    { label: '渠道编码', value: target.channelCode, tone: 'warning' as const },
    { label: '渠道类型', value: CHANNEL_TYPE_LABEL[target.channelType] },
    { label: 'AppKey', value: target.appKey ?? '-' },
  ]
})

const statusSummary = computed(() => {
  const target = statusTarget.value
  if (!target) return []
  const next = target.status === 'ACTIVE' ? '停用' : '启用'
  return [
    { label: '渠道编码', value: target.channelCode },
    { label: '渠道类型', value: CHANNEL_TYPE_LABEL[target.channelType] },
    { label: '变更后状态', value: next, tone: next === '停用' ? ('warning' as const) : ('default' as const) },
  ]
})

onMounted(() => {
  void loadChannels()
})
</script>

<template>
  <div class="external-channel-page">
    <PageHeader title="外部渠道" subtitle="管理商城回调与打款通道配置；密钥仅加密保存，商城回调密钥仅回显一次" />

    <div class="apple-card filter-bar">
      <div class="filter-item">
        <span class="filter-label">渠道类型</span>
        <el-select
          v-model="filterChannelType"
          clearable
          placeholder="全部类型"
          class="filter-select"
        >
          <el-option
            v-for="option in CHANNEL_TYPE_OPTIONS"
            :key="option.value"
            :label="option.label"
            :value="option.value"
          />
        </el-select>
      </div>
      <div class="filter-item">
        <span class="filter-label">状态</span>
        <el-select
          v-model="filterStatus"
          clearable
          placeholder="全部状态"
          class="filter-select narrow"
        >
          <el-option
            v-for="option in STATUS_OPTIONS"
            :key="option.value"
            :label="option.label"
            :value="option.value"
          />
        </el-select>
      </div>
      <div class="filter-actions">
        <el-button :loading="loading" @click="loadChannels">查询</el-button>
        <el-button @click="handleResetFilters">重置</el-button>
        <el-button :icon="Refresh" :loading="loading" @click="loadChannels">刷新</el-button>
        <el-button v-if="canWrite" type="primary" :icon="Plus" @click="openCreateDrawer">新建渠道</el-button>
      </div>
    </div>

    <el-alert v-if="loadError" type="error" show-icon :closable="false" class="load-error" :title="loadError">
      <div class="alert-action-row">
        <el-button size="small" @click="loadChannels">重试</el-button>
      </div>
    </el-alert>

    <div class="apple-card apple-table">
      <el-table
        v-loading="loading"
        class="apple-table"
        row-key="id"
        :data="channels"
        style="width: 100%"
      >
        <el-table-column prop="id" label="ID" width="80">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.id }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="channelCode" label="渠道编码" width="160">
          <template #default="{ row }">
            <span class="tabular-nums strong">{{ row.channelCode }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="channelType" label="渠道类型" width="140">
          <template #default="{ row }">
            <StatusBadge tone="info" :label="CHANNEL_TYPE_LABEL[row.channelType as ChannelType]" />
          </template>
        </el-table-column>
        <el-table-column prop="appKey" label="AppKey" width="220">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.appKey || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="密钥状态" width="110">
          <template #default="{ row }">
            <StatusBadge
              :tone="row.secretConfigured ? 'success' : 'neutral'"
              :label="row.secretConfigured ? '已配置' : '未配置'"
            />
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="90">
          <template #default="{ row }">
            <StatusBadge
              :tone="row.status === 'ACTIVE' ? 'success' : 'neutral'"
              :label="row.status === 'ACTIVE' ? '启用' : '停用'"
            />
          </template>
        </el-table-column>
        <el-table-column prop="updatedAt" label="更新时间" width="180">
          <template #default="{ row }">
            <span class="tabular-nums">{{ formatDateTime(row.updatedAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="260" fixed="right" align="right">
          <template #default="{ row }">
            <div class="row-actions">
              <el-button v-if="canWrite" link type="primary" size="small" @click="openEditDrawer(row as ChannelConfigView)">
                编辑
              </el-button>
              <el-button
                v-if="canWrite"
                link
                type="primary"
                size="small"
                :loading="rowLoadingId === row.id"
                @click="askToggleStatus(row as ChannelConfigView)"
              >
                {{ row.status === 'ACTIVE' ? '停用' : '启用' }}
              </el-button>
              <el-button
                v-if="canWrite && row.channelType === 'MALL_WEBHOOK'"
                link
                type="primary"
                size="small"
                @click="askRotate(row as ChannelConfigView)"
              >
                轮换密钥
              </el-button>
              <el-button v-if="canWrite" link type="danger" size="small" @click="askDelete(row as ChannelConfigView)">
                删除
              </el-button>
            </div>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无外部渠道" />
        </template>
      </el-table>
    </div>

    <ChannelFormDrawer
      v-model:open="drawerOpen"
      :channel="editingChannel"
      @created="handleDrawerCreated"
      @updated="handleDrawerUpdated"
    />

    <OneTimeSecretModal
      v-model:open="secretModalOpen"
      title="商城回调密钥"
      :channel-code="secretChannelCode"
      :app-key="secretAppKey"
      :secret="oneTimeSecret"
      @closed="clearOneTimeSecret"
    />

    <DangerConfirmModal
      v-model:open="statusConfirmOpen"
      :title="statusTarget?.status === 'ACTIVE' ? '停用外部渠道' : '启用外部渠道'"
      :summary="statusSummary"
      :warning="
        statusTarget?.status === 'ACTIVE'
          ? '停用后该渠道将不再接收或发起对应业务请求，请确认无进行中的业务依赖。'
          : '启用后该渠道将立即恢复参与对应业务处理。'
      "
      :require-reason="false"
      :confirm-text="statusTarget?.status === 'ACTIVE' ? '确认停用' : '确认启用'"
      :confirm-loading="rowLoadingId !== null"
      @confirm="handleStatusConfirm"
      @cancel="statusTarget = null"
    />

    <DangerConfirmModal
      v-model:open="deleteOpen"
      title="删除外部渠道"
      :summary="deleteSummary"
      warning="删除后该渠道立即停用且不再出现在列表中，关联回调将无法验签或打款将无法执行，该操作不可撤销。"
      :require-reason="false"
      :require-acknowledge="true"
      confirm-text="确认删除"
      :confirm-loading="deleteLoading"
      @confirm="handleDeleteConfirm"
      @cancel="deleteTarget = null"
    />

    <DangerConfirmModal
      v-model:open="rotateOpen"
      title="轮换商城回调密钥"
      :summary="rotateSummary"
      warning="轮换后旧密钥立即失效，商城侧需同步更新为新密钥，否则回调将验签失败。新密钥仅展示一次。"
      :require-reason="true"
      reason-label="轮换原因"
      reason-placeholder="请填写密钥轮换原因（用于安全审计记录）"
      :confirm-text="'确认轮换'"
      :confirm-loading="rotateLoading"
      @confirm="handleRotateConfirm"
      @cancel="rotateTarget = null"
    />
  </div>
</template>

<style scoped>
.external-channel-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.filter-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 12px 20px;
}

.filter-item {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.filter-label {
  color: var(--apple-text-secondary);
  font-size: 12px;
  line-height: 18px;
}

.filter-select {
  width: 240px;
}

.filter-select.narrow {
  width: 140px;
}

.filter-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-left: auto;
}

.load-error {
  margin: 0;
}

.alert-action-row {
  margin-top: 8px;
}

.strong {
  font-weight: 500;
}

.row-actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 0 2px;
}

.row-actions :deep(.el-button.is-link) {
  padding-inline: 4px;
}
</style>
