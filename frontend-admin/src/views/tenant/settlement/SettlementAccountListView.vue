<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import MoneyText from '@/components/MoneyText.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import DocumentCountHint from '@/components/DocumentCountHint.vue'
import DocumentPager from '@/components/DocumentPager.vue'
import DangerConfirmModal, {
  type DangerConfirmPayload,
  type DangerSummaryItem,
} from '@/components/DangerConfirmModal.vue'
import SettlementAccountDetailDrawer from './components/SettlementAccountDetailDrawer.vue'
import DistributorDetailDrawer from '../distributor/components/DistributorDetailDrawer.vue'
import { createSummaryMethod } from '@/utils/tableSummary'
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
const count = ref<number | null>(null)
const countLoading = ref(false)
const pageNo = ref(1)
const pageSize = ref(20)
const loading = ref(false)
const searched = ref(false)
const hasNext = computed(() => rows.value.length >= pageSize.value)
const summaryMethod = createSummaryMethod({
  moneyProps: ['frozenAmount', 'withdrawableAmount', 'pendingWithdrawAmount', 'arrearsAmount'],
})

const drawerOpen = ref(false)
const drawerDistributorId = ref<EntityId | null>(null)
const drawerRefreshKey = ref(0)
const distributorDetailOpen = ref(false)
const distributorDetailId = ref<EntityId | null>(null)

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
    ElMessage.warning('分销商 ID 必须为整数')
    return
  }
  loading.value = true
  try {
    const result = await listSettlementAccounts({ ...buildQuery(), withTotal: false })
    rows.value = result.items ?? []
    count.value = null
  } catch (error) {
    rows.value = []
    count.value = null
    ElMessage.error(error instanceof Error && error.message ? error.message : '加载结算账户失败')
  } finally {
    loading.value = false
  }
}

async function loadCount() {
  if (countLoading.value) return
  countLoading.value = true
  try {
    const result = await listSettlementAccounts({ ...buildQuery(), pageNo: 1, pageSize: 1, withTotal: true })
    count.value = result.total ?? 0
  } catch (error) {
    ElMessage.error(error instanceof Error && error.message ? error.message : '查询总条数失败')
  } finally {
    countLoading.value = false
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

function handlePrevPage() {
  if (pageNo.value <= 1) return
  pageNo.value -= 1
  void load()
}

function handleNextPage() {
  if (!hasNext.value) return
  pageNo.value += 1
  void load()
}

function handleSizeChange(size: number) {
  pageSize.value = size
  pageNo.value = 1
  void load()
}

function handleJumpPage(page: number) {
  pageNo.value = page
  void load()
}

function openDetail(record: SettlementAccountView) {
  drawerDistributorId.value = record.distributorId
  drawerOpen.value = true
}

function openDistributorDetail(distributorId: EntityId) {
  distributorDetailId.value = distributorId
  distributorDetailOpen.value = true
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
    ElMessage.error('账户存在在途提现金额，禁止人工核销')
    return
  }
  dangerLoading.value = true
  try {
    if (dangerAction.value === 'freeze') {
      await freezeSettlementAccount(target.distributorId, { reason: payload.reason })
      ElMessage.success('账户已止付')
    } else if (dangerAction.value === 'unfreeze') {
      await unfreezeSettlementAccount(target.distributorId, { reason: payload.reason })
      ElMessage.success('已解除账户止付')
    } else {
      const result = await manualClearanceSettlementAccount(target.distributorId, { reason: payload.reason })
      if (result.clearedFrozenAmount === 0 && result.clearedWithdrawableAmount === 0 && result.clearedArrearsAmount === 0) {
        ElMessage.info('账户三桶余额均为 0，无需核销')
      } else {
        ElMessage.success('人工核销已完成')
      }
    }
    dangerOpen.value = false
    drawerRefreshKey.value += 1
    await load()
  } catch (error) {
    ElMessage.error(error instanceof Error && error.message ? error.message : '操作失败')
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
  <div class="settlement-account-page document-page">
    <PageHeader title="结算账户" subtitle="按分销商查看四桶余额，执行账户止付、解除止付与不可逆人工核销">
      <template #extra>
        <el-button :loading="loading" @click="load">刷新</el-button>
      </template>
    </PageHeader>

    <div class="filter-bar apple-card">
      <div class="filter-fields">
        <div class="filter-item">
          <span class="filter-label">分销商 ID</span>
          <el-input
            v-model="filters.distributorId"
            class="filter-input tabular-nums"
            clearable
            placeholder="精确匹配"
            @keyup.enter="handleSearch"
          />
        </div>
        <div class="filter-item">
          <span class="filter-label">账户状态</span>
          <el-select v-model="filters.status" class="filter-select" clearable placeholder="全部状态">
            <el-option label="正常" value="NORMAL" />
            <el-option label="已止付" value="FROZEN" />
          </el-select>
        </div>
        <div class="filter-item">
          <span class="filter-label">待抵扣欠款</span>
          <el-select v-model="filters.hasArrears" class="filter-select" clearable placeholder="全部">
            <el-option label="存在欠款" :value="true" />
            <el-option label="无欠款" :value="false" />
          </el-select>
        </div>
      </div>
      <div class="filter-actions">
        <el-button type="primary" :loading="loading" @click="handleSearch">查询</el-button>
        <el-button @click="handleReset">重置</el-button>
      </div>
    </div>

    <div class="apple-card apple-table table-card">
      <el-table
        v-loading="loading"
        row-key="distributorId"
        :data="rows"
        :style="{ width: '100%' }"
        show-summary
        :summary-method="summaryMethod"
      >
        <el-table-column prop="distributorId" label="分销商 ID" width="130">
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              size="small"
              class="id-link"
              @click="openDistributorDetail(row.distributorId)"
            >
              {{ row.distributorId }}
            </el-button>
          </template>
        </el-table-column>
        <el-table-column prop="accountId" label="账户 ID" width="150">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.accountId }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="frozenAmount" label="冻结余额" width="130" align="right">
          <template #default="{ row }">
            <MoneyText :cents="row.frozenAmount" :colorize="false" />
          </template>
        </el-table-column>
        <el-table-column prop="withdrawableAmount" label="可提现余额" width="130" align="right">
          <template #default="{ row }">
            <MoneyText :cents="row.withdrawableAmount" :colorize="false" />
          </template>
        </el-table-column>
        <el-table-column prop="pendingWithdrawAmount" label="提现中金额" width="130" align="right">
          <template #default="{ row }">
            <MoneyText :cents="row.pendingWithdrawAmount" :colorize="false" />
          </template>
        </el-table-column>
        <el-table-column prop="arrearsAmount" label="待抵扣欠款" width="130" align="right">
          <template #default="{ row }">
            <MoneyText
              :cents="row.arrearsAmount"
              :colorize="false"
              :class="{ 'is-arrears': row.arrearsAmount > 0 }"
            />
          </template>
        </el-table-column>
        <el-table-column label="账户状态" width="100">
          <template #default="{ row }">
            <StatusBadge
              :tone="row.status === 'FROZEN' ? 'warning' : 'success'"
              :label="row.status === 'FROZEN' ? '已止付' : '正常'"
            />
          </template>
        </el-table-column>
        <el-table-column label="更新时间" width="170">
          <template #default="{ row }">
            <span class="tabular-nums">{{ formatDateTime(row.updatedAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="260" fixed="right" align="right">
          <template #default="{ row }">
            <el-space :size="4">
              <el-button link type="primary" size="small" @click="openDetail(row)">详情</el-button>
              <template v-if="canApprove">
                <el-button
                  v-if="row.status === 'NORMAL'"
                  link
                  type="danger"
                  size="small"
                  @click="openWrite('freeze', row)"
                >
                  账户止付
                </el-button>
                <el-button v-else link type="primary" size="small" @click="openWrite('unfreeze', row)">
                  解除止付
                </el-button>
                <el-button link type="danger" size="small" @click="openWrite('clearance', row)">
                  人工核销
                </el-button>
              </template>
            </el-space>
          </template>
        </el-table-column>

        <template #empty>
          <el-empty :description="searched && hasActiveFilter ? '当前筛选条件下无匹配记录' : '暂无数据'">
            <el-button v-if="searched && hasActiveFilter" @click="handleReset">重置筛选</el-button>
          </el-empty>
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

    <SettlementAccountDetailDrawer
      v-model:open="drawerOpen"
      :distributor-id="drawerDistributorId"
      :refresh-key="drawerRefreshKey"
    />

    <DistributorDetailDrawer
      :open="distributorDetailOpen"
      :distributor-id="distributorDetailId"
      @close="distributorDetailOpen = false"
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
  flex-shrink: 0;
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
  color: var(--apple-error-text);
  font-weight: 600;
}

.id-link {
  padding: 0;
  font-variant-numeric: tabular-nums;
}

.table-card {
  padding: 12px 16px 16px;
}

.table-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 12px;
}
</style>
