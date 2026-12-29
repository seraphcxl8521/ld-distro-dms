<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { message } from 'ant-design-vue'
import PageHeader from '@/components/PageHeader.vue'
import MoneyText from '@/components/MoneyText.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import DangerConfirmModal, {
  type DangerConfirmPayload,
  type DangerSummaryItem,
} from '@/components/DangerConfirmModal.vue'
import SettlementAccountDetailDrawer from './components/SettlementAccountDetailDrawer.vue'
import {
  freezeSettlementAccount,
  listSettlementAccounts,
  manualClearanceSettlementAccount,
  unfreezeSettlementAccount,
  type SettlementAccountListQuery,
  type SettlementAccountStatus,
  type SettlementAccountView,
} from '@/api/settlementAccount'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import { hasPermission } from '@/utils/permission'
import { formatCentsToYuan } from '@/utils/format'
import type { EntityId } from '@/api/types'

type WriteAction = 'freeze' | 'unfreeze' | 'clearance'

const auth = useTenantAuthStore()
const canApprove = computed(() => hasPermission(auth.permissions, 'withdrawal:approve'))

const filters = reactive<{
  distributorId: string
  status: SettlementAccountStatus | undefined
  hasArrears: boolean | undefined
}>({
  distributorId: '',
  status: undefined,
  hasArrears: undefined,
})

const rows = ref<SettlementAccountView[]>([])
const total = ref(0)
const pageNo = ref(1)
const pageSize = ref(20)
const loading = ref(false)
const searched = ref(false)

const drawerOpen = ref(false)
const drawerDistributorId = ref<EntityId | null>(null)
const drawerRefreshKey = ref(0)

const dangerOpen = ref(false)
const dangerAction = ref<WriteAction>('freeze')
const dangerTarget = ref<SettlementAccountView | null>(null)
const dangerLoading = ref(false)

function buildQuery(): SettlementAccountListQuery {
  const distributorText = filters.distributorId.trim()
  const distributorId = distributorText ? Number(distributorText) : undefined
  return {
    distributorId: distributorId !== undefined && Number.isSafeInteger(distributorId) ? distributorId : undefined,
    status: filters.status,
    hasArrears: filters.hasArrears,
    pageNo: pageNo.value,
    pageSize: pageSize.value,
  }
}

async function load() {
  if (filters.distributorId.trim() && buildQuery().distributorId === undefined) {
    message.warning('分销商 ID 必须为整数')
    return
  }
  loading.value = true
  try {
    const result = await listSettlementAccounts(buildQuery())
    rows.value = result.items ?? []
    total.value = result.total ?? 0
  } catch (error) {
    message.error(error instanceof Error && error.message ? error.message : '加载结算账户失败')
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  pageNo.value = 1
  searched.value = true
  void load()
}

function handleReset() {
  filters.distributorId = ''
  filters.status = undefined
  filters.hasArrears = undefined
  pageNo.value = 1
  searched.value = true
  void load()
}

function handlePageChange(nextPage: number, nextSize: number) {
  pageNo.value = nextPage
  pageSize.value = nextSize
  void load()
}

function openDetail(record: SettlementAccountView) {
  drawerDistributorId.value = record.distributorId
  drawerOpen.value = true
}

function openWrite(action: WriteAction, record: SettlementAccountView) {
  dangerAction.value = action
  dangerTarget.value = record
  dangerOpen.value = true
}

const dangerTitle = computed(() => {
  if (dangerAction.value === 'freeze') return '确认账户止付'
  if (dangerAction.value === 'unfreeze') return '确认解除账户止付'
  return '确认人工核销'
})

const dangerConfirmText = computed(() => {
  if (dangerAction.value === 'freeze') return '确认止付'
  if (dangerAction.value === 'unfreeze') return '确认解除'
  return '确认人工核销'
})

const dangerTargetName = computed(() => {
  const target = dangerTarget.value
  return target ? `分销商 #${target.distributorId}` : '-'
})

const dangerSummary = computed<DangerSummaryItem[]>(() => {
  const target = dangerTarget.value
  if (!target) return []
  const bucketItems: DangerSummaryItem[] = [
    { label: '冻结余额', value: `¥${formatCentsToYuan(target.frozenAmount)}` },
    { label: '可提现余额', value: `¥${formatCentsToYuan(target.withdrawableAmount)}` },
    { label: '提现中金额', value: `¥${formatCentsToYuan(target.pendingWithdrawAmount)}` },
    { label: '待抵扣欠款', value: `¥${formatCentsToYuan(target.arrearsAmount)}`, tone: target.arrearsAmount > 0 ? 'danger' : 'default' },
  ]
  if (dangerAction.value === 'clearance') {
    return [
      { label: '分销商', value: dangerTargetName.value },
      { label: '当前账户状态', value: target.status === 'FROZEN' ? '已止付' : '正常' },
      { label: '将被清零 · 冻结余额', value: `¥${formatCentsToYuan(target.frozenAmount)}`, tone: 'danger' },
      { label: '将被清零 · 可提现余额', value: `¥${formatCentsToYuan(target.withdrawableAmount)}`, tone: 'danger' },
      { label: '将被清零 · 待抵扣欠款', value: `¥${formatCentsToYuan(target.arrearsAmount)}`, tone: 'danger' },
      {
        label: '在途提现中金额（不清零）',
        value: `¥${formatCentsToYuan(target.pendingWithdrawAmount)}`,
        tone: target.pendingWithdrawAmount > 0 ? 'warning' : 'default',
      },
    ]
  }
  return [{ label: '分销商', value: dangerTargetName.value }, ...bucketItems]
})

const hasPendingWithdraw = computed(() => (dangerTarget.value?.pendingWithdrawAmount ?? 0) > 0)

const dangerWarning = computed(() => {
  const name = dangerTargetName.value
  if (dangerAction.value === 'freeze') {
    return `止付后${name}的结算账户将禁止发起新提现，不影响已有在途提现与分润入账。`
  }
  if (dangerAction.value === 'unfreeze') {
    return `解除止付后${name}的结算账户将恢复正常，可重新发起提现申请。`
  }
  if (hasPendingWithdraw.value) {
    return `该账户存在在途提现金额 ¥${formatCentsToYuan(dangerTarget.value?.pendingWithdrawAmount)}，必须等待打款收敛至终态后才能人工核销；前端已阻止提交。人工核销将不可逆清零冻结余额、可提现余额与待抵扣欠款，并逐桶写入资金流水。`
  }
  return '人工核销将不可逆清零该账户的冻结余额、可提现余额与待抵扣欠款，并逐桶写入资金流水，操作完成后无法撤销。'
})

function formatDateTime(value: string | null | undefined): string {
  if (!value) return '-'
  return value.replace('T', ' ').slice(0, 19)
}

async function handleDangerConfirm(payload: DangerConfirmPayload) {
  const target = dangerTarget.value
  if (!target) return
  if (dangerAction.value === 'clearance' && hasPendingWithdraw.value) {
    message.error('账户存在在途提现金额，禁止人工核销')
    return
  }
  dangerLoading.value = true
  try {
    if (dangerAction.value === 'freeze') {
      await freezeSettlementAccount(target.distributorId, { reason: payload.reason })
      message.success('账户已止付')
    } else if (dangerAction.value === 'unfreeze') {
      await unfreezeSettlementAccount(target.distributorId, { reason: payload.reason })
      message.success('已解除账户止付')
    } else {
      const result = await manualClearanceSettlementAccount(target.distributorId, { reason: payload.reason })
      if (result.clearedFrozenAmount === 0 && result.clearedWithdrawableAmount === 0 && result.clearedArrearsAmount === 0) {
        message.info('账户三桶余额均为 0，无需核销')
      } else {
        message.success('人工核销已完成')
      }
    }
    dangerOpen.value = false
    drawerRefreshKey.value += 1
    await load()
  } catch (error) {
    message.error(error instanceof Error && error.message ? error.message : '操作失败')
  } finally {
    dangerLoading.value = false
  }
}

const columns = [
  { title: '分销商 ID', key: 'distributorId', width: 130 },
  { title: '账户 ID', key: 'accountId', width: 150 },
  { title: '冻结余额', key: 'frozenAmount', width: 130, align: 'right' as const },
  { title: '可提现余额', key: 'withdrawableAmount', width: 130, align: 'right' as const },
  { title: '提现中金额', key: 'pendingWithdrawAmount', width: 130, align: 'right' as const },
  { title: '待抵扣欠款', key: 'arrearsAmount', width: 130, align: 'right' as const },
  { title: '账户状态', key: 'status', width: 100 },
  { title: '更新时间', key: 'updatedAt', width: 170 },
  { title: '操作', key: 'actions', width: 260, fixed: 'right' as const },
]

const hasActiveFilter = computed(
  () => filters.distributorId.trim() !== '' || filters.status !== undefined || filters.hasArrears !== undefined,
)

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="settlement-account-page">
    <PageHeader title="结算账户" subtitle="按分销商查看四桶余额，执行账户止付、解除止付与不可逆人工核销">
      <template #extra>
        <a-button :loading="loading" @click="load">刷新</a-button>
      </template>
    </PageHeader>

    <div class="filter-bar apple-card">
      <div class="filter-fields">
        <div class="filter-item">
          <span class="filter-label">分销商 ID</span>
          <a-input
            v-model:value="filters.distributorId"
            class="filter-input tabular-nums"
            allow-clear
            placeholder="精确匹配"
            @press-enter="handleSearch"
          />
        </div>
        <div class="filter-item">
          <span class="filter-label">账户状态</span>
          <a-select
            v-model:value="filters.status"
            class="filter-select"
            allow-clear
            placeholder="全部状态"
            :options="[
              { label: '正常', value: 'NORMAL' },
              { label: '已止付', value: 'FROZEN' },
            ]"
          />
        </div>
        <div class="filter-item">
          <span class="filter-label">待抵扣欠款</span>
          <a-select
            v-model:value="filters.hasArrears"
            class="filter-select"
            allow-clear
            placeholder="全部"
            :options="[
              { label: '存在欠款', value: true },
              { label: '无欠款', value: false },
            ]"
          />
        </div>
      </div>
      <div class="filter-actions">
        <a-button type="primary" :loading="loading" @click="handleSearch">查询</a-button>
        <a-button @click="handleReset">重置</a-button>
      </div>
    </div>

    <div class="apple-card apple-table">
      <a-table
        row-key="distributorId"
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
        :scroll="{ x: 1320 }"
      >
        <template #emptyText>
          <a-empty :description="searched && hasActiveFilter ? '当前筛选条件下无匹配记录' : '暂无数据'">
            <a-button v-if="searched && hasActiveFilter" @click="handleReset">重置筛选</a-button>
          </a-empty>
        </template>

        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'distributorId'">
            <span class="tabular-nums">{{ record.distributorId }}</span>
          </template>
          <template v-else-if="column.key === 'accountId'">
            <span class="tabular-nums">{{ record.accountId }}</span>
          </template>
          <template v-else-if="column.key === 'frozenAmount'">
            <MoneyText :cents="record.frozenAmount" :colorize="false" />
          </template>
          <template v-else-if="column.key === 'withdrawableAmount'">
            <MoneyText :cents="record.withdrawableAmount" :colorize="false" />
          </template>
          <template v-else-if="column.key === 'pendingWithdrawAmount'">
            <MoneyText :cents="record.pendingWithdrawAmount" :colorize="false" />
          </template>
          <template v-else-if="column.key === 'arrearsAmount'">
            <MoneyText
              :cents="record.arrearsAmount"
              :colorize="false"
              :class="{ 'is-arrears': record.arrearsAmount > 0 }"
            />
          </template>
          <template v-else-if="column.key === 'status'">
            <StatusBadge
              :tone="record.status === 'FROZEN' ? 'warning' : 'success'"
              :label="record.status === 'FROZEN' ? '已止付' : '正常'"
            />
          </template>
          <template v-else-if="column.key === 'updatedAt'">
            <span class="tabular-nums">{{ formatDateTime(record.updatedAt) }}</span>
          </template>
          <template v-else-if="column.key === 'actions'">
            <a-space :size="4">
              <a-button type="link" size="small" @click="openDetail(record)">详情</a-button>
              <template v-if="canApprove">
                <a-button
                  v-if="record.status === 'NORMAL'"
                  type="link"
                  size="small"
                  danger
                  @click="openWrite('freeze', record)"
                >
                  账户止付
                </a-button>
                <a-button
                  v-else
                  type="link"
                  size="small"
                  @click="openWrite('unfreeze', record)"
                >
                  解除止付
                </a-button>
                <a-button type="link" size="small" danger @click="openWrite('clearance', record)">
                  人工核销
                </a-button>
              </template>
            </a-space>
          </template>
        </template>
      </a-table>
    </div>

    <SettlementAccountDetailDrawer
      v-model:open="drawerOpen"
      :distributor-id="drawerDistributorId"
      :refresh-key="drawerRefreshKey"
    />

    <DangerConfirmModal
      v-model:open="dangerOpen"
      :title="dangerTitle"
      :summary="dangerSummary"
      :warning="dangerWarning"
      :require-reason="true"
      :reason-label="dangerAction === 'clearance' ? '核销原因' : '止付/解冻原因'"
      :reason-placeholder="
        dangerAction === 'clearance'
          ? '请填写人工核销原因（必填，将记入审计与资金流水）'
          : '请填写账户止付/解除止付原因（必填）'
      "
      :require-acknowledge="dangerAction === 'clearance'"
      acknowledge-text="我已确认将不可逆清零该账户的冻结余额、可提现余额与待抵扣欠款，并了解该操作无法撤销"
      :confirm-text="dangerConfirmText"
      :confirm-loading="dangerLoading"
      @confirm="handleDangerConfirm"
    />
  </div>
</template>

<style scoped>
.filter-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  justify-content: space-between;
  gap: 12px 16px;
  margin-bottom: 16px;
}

.filter-fields {
  display: flex;
  flex: 1;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 12px;
  min-width: 0;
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
  width: 180px;
}

.filter-select {
  width: 148px;
}

.filter-actions {
  display: flex;
  gap: 8px;
}

.is-arrears {
  color: var(--apple-error);
  font-weight: 600;
}
</style>
