<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { message, type TableColumnsType } from 'ant-design-vue'
import DangerConfirmModal, {
  type DangerConfirmPayload,
  type DangerSummaryItem,
} from '@/components/DangerConfirmModal.vue'
import MoneyText from '@/components/MoneyText.vue'
import PiiPlaintextButton from '@/components/PiiPlaintextButton.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { ApiError } from '@/api/http'
import {
  approveWithdrawal,
  formatDateTime,
  getPayeePlaintext,
  getWithdrawalDetail,
  PAYOUT_CHANNEL_LABELS,
  PAYOUT_ORDER_STATUS_META,
  rejectWithdrawal,
  retryPayout,
  terminateWithdrawal,
  WITHDRAWAL_STATUS_META,
  type PayeePlaintextView,
  type PayoutChannel,
  type PayoutExecutionResult,
  type PayoutOrderStatus,
  type PayoutOrderView,
  type WithdrawalDetailView,
  type WithdrawalOperationResult,
  type WithdrawalStatus,
  type WithdrawalSummaryView,
} from '@/api/withdrawal'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import { hasPermission } from '@/utils/permission'
import type { EntityId } from '@/api/types'

type DangerAction = 'approve' | 'reject' | 'terminate' | 'retry'

interface DangerActionMeta {
  title: string
  warning: string
  confirmText: string
  reasonPlaceholder: string
}

const DANGER_ACTION_META: Record<DangerAction, DangerActionMeta> = {
  approve: {
    title: '审批通过并触发打款',
    warning: '审批通过后将立即向外部打款渠道发起真实资金划拨，请核对金额与收款信息；该操作不可撤回。',
    confirmText: '确认通过并打款',
    reasonPlaceholder: '请输入审批通过原因',
  },
  reject: {
    title: '拒绝提现申请',
    warning: '拒绝后冻结金额将退回分销商可提现余额，提现申请进入终态「已拒绝」。',
    confirmText: '确认拒绝',
    reasonPlaceholder: '请输入拒绝原因',
  },
  terminate: {
    title: '终止提现申请',
    warning: '终止后冻结金额将退回分销商可提现余额，已失败的打款执行单保留记录，提现申请进入终态「已终止」。',
    confirmText: '确认终止',
    reasonPlaceholder: '请输入终止原因',
  },
  retry: {
    title: '原单重试打款',
    warning: '将按原提现申请单新建一笔打款执行单（尝试次数 +1）并向外部渠道发起真实资金划拨。',
    confirmText: '确认重试打款',
    reasonPlaceholder: '请输入重试原因',
  },
}

const props = defineProps<{
  /** 抽屉是否打开 */
  open: boolean
  /** 当前查看的提现申请 ID */
  withdrawalId: EntityId | null
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
  changed: []
}>()

const tenantAuth = useTenantAuthStore()
const canApprove = computed(() => hasPermission(tenantAuth.permissions, 'withdrawal:approve'))
const canRetry = computed(() => hasPermission(tenantAuth.permissions, 'payout:retry'))

const loading = ref(false)
const detail = ref<WithdrawalDetailView | null>(null)
const withdrawal = computed<WithdrawalSummaryView | null>(() => detail.value?.withdrawal ?? null)
const payoutAttempts = computed<PayoutOrderView[]>(() => detail.value?.payoutAttempts ?? [])

const dangerAction = ref<DangerAction | null>(null)
const dangerOpen = ref(false)
const submitting = ref(false)

let detailSeq = 0

function notifyError(error: unknown, fallback: string) {
  // 普通 403 已由 HTTP 拦截器统一提示
  if (error instanceof ApiError && error.httpStatus === 403) return
  message.error(error instanceof ApiError && error.message ? error.message : fallback)
}

async function loadDetail(id: EntityId) {
  const seq = ++detailSeq
  loading.value = true
  try {
    const result = await getWithdrawalDetail(id)
    if (seq !== detailSeq) return
    detail.value = result
  } catch (error) {
    if (seq !== detailSeq) return
    detail.value = null
    notifyError(error, '加载提现申请详情失败')
  } finally {
    if (seq === detailSeq) loading.value = false
  }
}

function handleOpenChange(value: boolean) {
  emit('update:open', value)
}

// 关闭抽屉时立即清空详情，使 PiiPlaintextButton 同步卸载并销毁明文
watch(
  () => props.open,
  (open) => {
    if (open) {
      if (props.withdrawalId !== null) {
        void loadDetail(props.withdrawalId)
      }
    } else {
      detailSeq += 1
      detail.value = null
      loading.value = false
      dangerOpen.value = false
      dangerAction.value = null
    }
  },
)

watch(
  () => props.withdrawalId,
  (id) => {
    if (props.open && id !== null) {
      void loadDetail(id)
    }
  },
)

/** 将明文收款信息拼成一行展示文案（仅由 PiiPlaintextButton 内存持有） */
function formatPayeePlaintext(view: PayeePlaintextView): string {
  const info = view.payeeInfo ?? {}
  if (view.payoutChannel === 'BANK') {
    const head = [info.bankName, info.cardNo].filter(Boolean).join(' ')
    return info.accountName ? `${head} (${info.accountName})` : head
  }
  const target = view.payoutChannel === 'ALIPAY' ? info.account : info.openId
  return info.realName ? `${target ?? ''} (${info.realName})` : (target ?? '')
}

const payeeFetcher = computed(() => {
  const id = withdrawal.value?.id
  return async () => {
    if (id === undefined) return ''
    return formatPayeePlaintext(await getPayeePlaintext(id))
  }
})

function openDanger(action: DangerAction) {
  dangerAction.value = action
  dangerOpen.value = true
}

const dangerMeta = computed<DangerActionMeta | null>(() =>
  dangerAction.value ? DANGER_ACTION_META[dangerAction.value] : null,
)

const dangerSummary = computed<DangerSummaryItem[]>(() => {
  const current = withdrawal.value
  if (!current) return []
  return [
    { label: '提现单号', value: current.withdrawNo },
    { label: '分销商 ID', value: current.distributorId },
    { label: '结算账户 ID', value: current.accountId },
    { label: '申请金额', value: `¥${(current.applyAmount / 100).toFixed(2)}` },
    { label: '手续费', value: `¥${(current.feeAmount / 100).toFixed(2)}` },
    { label: '实到金额', value: `¥${(current.actualAmount / 100).toFixed(2)}`, tone: 'warning' },
    { label: '打款渠道', value: PAYOUT_CHANNEL_LABELS[current.payoutChannel] ?? current.payoutChannel },
    { label: '收款信息（脱敏）', value: current.payeeInfoMasked || '-' },
    {
      label: '当前状态',
      value: WITHDRAWAL_STATUS_META[current.status]?.label ?? current.status,
      tone: current.status === 'PAY_FAILED' ? 'danger' : 'default',
    },
  ]
})

function describePayoutResult(result: PayoutExecutionResult): string {
  const payout = PAYOUT_ORDER_STATUS_META[result.payoutStatus]?.label ?? result.payoutStatus
  const status = WITHDRAWAL_STATUS_META[result.withdrawalStatus]?.label ?? result.withdrawalStatus
  return `打款执行单 ${result.payoutNo}（第 ${result.attemptNo} 次）${payout}，提现申请状态：${status}`
}

function describeOperationResult(result: WithdrawalOperationResult): string {
  const status = WITHDRAWAL_STATUS_META[result.status]?.label ?? result.status
  return `提现申请 ${result.withdrawNo} 已变更为「${status}」`
}

async function handleDangerConfirm(payload: DangerConfirmPayload) {
  const action = dangerAction.value
  const current = withdrawal.value
  if (!action || !current || submitting.value) return
  submitting.value = true
  try {
    if (action === 'approve') {
      // 后端 /approve 与 /retry-payout 不接收 reason，确认原因仅在前端强制校验
      message.success(describePayoutResult(await approveWithdrawal(current.id)))
    } else if (action === 'reject') {
      message.success(describeOperationResult(await rejectWithdrawal(current.id, payload.reason)))
    } else if (action === 'terminate') {
      message.success(describeOperationResult(await terminateWithdrawal(current.id, payload.reason)))
    } else {
      message.success(describePayoutResult(await retryPayout(current.id)))
    }
    dangerOpen.value = false
    emit('changed')
    if (props.open && props.withdrawalId !== null) {
      await loadDetail(props.withdrawalId)
    }
  } catch (error) {
    notifyError(error, '操作失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}

const attemptColumns: TableColumnsType<PayoutOrderView> = [
  { title: '打款单号', dataIndex: 'payoutNo', key: 'payoutNo', width: 170 },
  { title: '尝试次数', dataIndex: 'attemptNo', key: 'attemptNo', width: 88, align: 'right' },
  { title: '打款金额', dataIndex: 'amount', key: 'amount', width: 120, align: 'right' },
  { title: '状态', dataIndex: 'status', key: 'status', width: 100 },
  { title: '通道流水号', dataIndex: 'channelTradeNo', key: 'channelTradeNo', width: 170 },
  { title: '失败原因', dataIndex: 'failMessage', key: 'failMessage', width: 180, ellipsis: true },
  { title: '发起时间', dataIndex: 'createdAt', key: 'createdAt', width: 165 },
  { title: '打款成功时间', dataIndex: 'paidAt', key: 'paidAt', width: 165 },
  { title: '打款失败时间', dataIndex: 'failedAt', key: 'failedAt', width: 165 },
]
</script>

<template>
  <a-drawer
    :open="props.open"
    title="提现申请详情"
    :width="820"
    destroy-on-close
    @update:open="handleOpenChange"
  >
    <a-spin :spinning="loading">
      <div v-if="props.open && withdrawal" class="withdrawal-detail">
        <div class="detail-top">
          <div class="detail-heading">
            <span class="detail-no tabular-nums">{{ withdrawal.withdrawNo }}</span>
            <StatusBadge
              :tone="WITHDRAWAL_STATUS_META[withdrawal.status]?.tone ?? 'neutral'"
              :label="WITHDRAWAL_STATUS_META[withdrawal.status]?.label ?? withdrawal.status"
            />
          </div>
          <div class="detail-actions">
            <template v-if="withdrawal.status === 'PENDING_REVIEW'">
              <a-button v-if="canApprove" type="primary" danger @click="openDanger('approve')">
                审批通过
              </a-button>
              <a-button v-if="canApprove" danger @click="openDanger('reject')">拒绝</a-button>
            </template>
            <template v-else-if="withdrawal.status === 'PAY_FAILED'">
              <a-button v-if="canRetry" type="primary" @click="openDanger('retry')">重试打款</a-button>
              <a-button v-if="canApprove" danger @click="openDanger('terminate')">终止</a-button>
            </template>
          </div>
        </div>

        <section class="detail-section">
          <h3 class="section-title">基本信息</h3>
          <a-descriptions :column="2" size="small" bordered>
            <a-descriptions-item label="提现单号">
              <span class="tabular-nums">{{ withdrawal.withdrawNo }}</span>
            </a-descriptions-item>
            <a-descriptions-item label="状态">
              <StatusBadge
                :tone="WITHDRAWAL_STATUS_META[withdrawal.status]?.tone ?? 'neutral'"
                :label="WITHDRAWAL_STATUS_META[withdrawal.status]?.label ?? withdrawal.status"
              />
            </a-descriptions-item>
            <a-descriptions-item label="分销商 ID">
              <span class="tabular-nums">{{ withdrawal.distributorId }}</span>
            </a-descriptions-item>
            <a-descriptions-item label="结算账户 ID">
              <span class="tabular-nums">{{ withdrawal.accountId }}</span>
            </a-descriptions-item>
            <a-descriptions-item label="申请金额">
              <MoneyText :cents="withdrawal.applyAmount" :colorize="false" />
            </a-descriptions-item>
            <a-descriptions-item label="手续费">
              <MoneyText :cents="withdrawal.feeAmount" :colorize="false" />
            </a-descriptions-item>
            <a-descriptions-item label="实到金额">
              <MoneyText :cents="withdrawal.actualAmount" :colorize="false" />
            </a-descriptions-item>
            <a-descriptions-item label="打款渠道">
              {{ PAYOUT_CHANNEL_LABELS[withdrawal.payoutChannel] ?? withdrawal.payoutChannel }}
            </a-descriptions-item>
            <a-descriptions-item label="收款信息" :span="2">
              <PiiPlaintextButton :masked-value="withdrawal.payeeInfoMasked || '-'" :fetcher="payeeFetcher" />
            </a-descriptions-item>
            <a-descriptions-item label="申请时间">
              <span class="tabular-nums">{{ formatDateTime(withdrawal.createdAt) }}</span>
            </a-descriptions-item>
            <a-descriptions-item label="审核人 ID">
              <span class="tabular-nums">{{ withdrawal.reviewerId ?? '-' }}</span>
            </a-descriptions-item>
            <a-descriptions-item label="审核时间">
              <span class="tabular-nums">{{ formatDateTime(withdrawal.reviewedAt) }}</span>
            </a-descriptions-item>
            <a-descriptions-item label="打款时间">
              <span class="tabular-nums">{{ formatDateTime(withdrawal.paidAt) }}</span>
            </a-descriptions-item>
            <a-descriptions-item label="终止时间" :span="2">
              <span class="tabular-nums">{{ formatDateTime(withdrawal.terminatedAt) }}</span>
            </a-descriptions-item>
            <a-descriptions-item label="驳回/终止原因" :span="2">
              {{ withdrawal.rejectOrTerminateReason || '-' }}
            </a-descriptions-item>
          </a-descriptions>
        </section>

        <section class="detail-section">
          <h3 class="section-title">打款执行单</h3>
          <a-table
            row-key="id"
            class="apple-table"
            size="small"
            :columns="attemptColumns"
            :data-source="payoutAttempts"
            :pagination="false"
            :scroll="{ x: 1160 }"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'payoutNo'">
                <span class="tabular-nums">{{ record.payoutNo }}</span>
              </template>
              <template v-else-if="column.key === 'attemptNo'">
                <span class="tabular-nums">{{ record.attemptNo }}</span>
              </template>
              <template v-else-if="column.key === 'amount'">
                <MoneyText :cents="record.amount" :colorize="false" />
              </template>
              <template v-else-if="column.key === 'status'">
                <StatusBadge
                  :tone="PAYOUT_ORDER_STATUS_META[record.status as PayoutOrderStatus]?.tone ?? 'neutral'"
                  :label="PAYOUT_ORDER_STATUS_META[record.status as PayoutOrderStatus]?.label ?? record.status"
                />
              </template>
              <template v-else-if="column.key === 'channelTradeNo'">
                <span class="tabular-nums">{{ record.channelTradeNo || '-' }}</span>
              </template>
              <template v-else-if="column.key === 'failMessage'">
                {{ record.failMessage || '-' }}
              </template>
              <template v-else-if="column.key === 'createdAt'">
                <span class="tabular-nums">{{ formatDateTime(record.createdAt) }}</span>
              </template>
              <template v-else-if="column.key === 'paidAt'">
                <span class="tabular-nums">{{ formatDateTime(record.paidAt) }}</span>
              </template>
              <template v-else-if="column.key === 'failedAt'">
                <span class="tabular-nums">{{ formatDateTime(record.failedAt) }}</span>
              </template>
            </template>
            <template #emptyText>
              <a-empty description="暂无打款执行单" />
            </template>
          </a-table>
        </section>
      </div>
      <a-empty v-else-if="!loading" description="暂无提现申请详情" />
    </a-spin>

    <DangerConfirmModal
      v-if="dangerMeta"
      v-model:open="dangerOpen"
      :title="dangerMeta.title"
      :summary="dangerSummary"
      :warning="dangerMeta.warning"
      :confirm-text="dangerMeta.confirmText"
      :reason-placeholder="dangerMeta.reasonPlaceholder"
      :require-reason="true"
      :confirm-loading="submitting"
      @confirm="handleDangerConfirm"
    />
  </a-drawer>
</template>

<style scoped>
.withdrawal-detail {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.detail-top {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.detail-heading {
  display: flex;
  align-items: center;
  gap: 10px;
}

.detail-no {
  color: var(--apple-text);
  font-size: 16px;
  font-weight: 600;
}

.detail-actions {
  display: flex;
  gap: 8px;
}

.detail-section {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.section-title {
  margin: 0;
  color: var(--apple-text);
  font-size: 14px;
  font-weight: 600;
}

.withdrawal-detail :deep(.ant-descriptions-item-label) {
  width: 128px;
  color: var(--apple-text-secondary);
  font-size: 12px;
}
</style>
