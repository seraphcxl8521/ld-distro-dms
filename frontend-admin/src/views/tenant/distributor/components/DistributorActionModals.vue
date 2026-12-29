<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { message } from 'ant-design-vue'
import { ApiError } from '@/api/http'
import DangerConfirmModal, { type DangerConfirmPayload, type DangerSummaryItem } from '@/components/DangerConfirmModal.vue'
import type { EntityId } from '@/api/types'
import {
  DISTRIBUTOR_STATUS_META,
  adjustDistributorTier,
  freezeDistributor,
  rejectDistributor,
  reparentDistributor,
  resetDistributorPassword,
  terminateDistributor,
  unfreezeDistributor,
  type DistributorActionType,
  type DistributorSummaryView,
  type TierView,
} from '@/api/distributor'

interface Props {
  /** 当前操作的分销商 */
  distributor: DistributorSummaryView | null
  /** 分销商等级下拉数据 */
  tiers: TierView[]
}

const props = defineProps<Props>()

const action = defineModel<DistributorActionType | null>('action', { required: true })

const emit = defineEmits<{
  success: [action: DistributorActionType]
}>()

const submitting = ref(false)
const reason = ref('')
const newParentId = ref<EntityId | null>(null)
const reparentConfirmOpen = ref(false)
const terminateConfirmOpen = ref(false)
const targetTierId = ref<EntityId | null>(null)
const newPassword = ref('')
const confirmPassword = ref('')

const tierOptions = computed(() =>
  props.tiers.map((tier) => ({ label: `${tier.tierName}（Lv.${tier.tierLevel}）`, value: tier.id })),
)

const statusLabel = computed(() => {
  const status = props.distributor?.status
  return status ? DISTRIBUTOR_STATUS_META[status].label : '-'
})

const reparentSummary = computed<DangerSummaryItem[]>(() => {
  const d = props.distributor
  if (!d) return []
  return [
    { label: '分销商编号', value: d.distributorNo },
    { label: '昵称', value: d.nickname || '-' },
    { label: '脱敏手机号', value: d.mobileMasked },
    { label: '当前上级分销商 ID', value: d.parentId },
    { label: '当前层级深度', value: d.depth },
    { label: '新上级分销商 ID', value: newParentId.value ?? '-', tone: 'warning' },
  ]
})

const terminateSummary = computed<DangerSummaryItem[]>(() => {
  const d = props.distributor
  if (!d) return []
  return [
    { label: '分销商编号', value: d.distributorNo },
    { label: '昵称', value: d.nickname || '-' },
    { label: '脱敏手机号', value: d.mobileMasked },
    { label: '当前状态', value: statusLabel.value, tone: 'warning' },
    { label: '直推有效分销商数', value: d.directActiveCount },
  ]
})

// 清退为不可逆终态：确认词 + 勾选确认 + 必填原因
const terminateOpen = computed({
  get: () => action.value === 'terminate' && terminateConfirmOpen.value,
  set: (value: boolean) => {
    terminateConfirmOpen.value = value
    if (!value && !submitting.value) action.value = null
  },
})

const reparentOpen = computed({
  get: () => action.value === 'reparent' && reparentConfirmOpen.value,
  set: (value: boolean) => {
    reparentConfirmOpen.value = value
    if (!value && !submitting.value) action.value = null
  },
})

const reparentInputOpen = computed(() => action.value === 'reparent' && !reparentConfirmOpen.value)

watch(action, (next) => {
  submitting.value = false
  reason.value = ''
  newParentId.value = null
  targetTierId.value = next === 'adjustTier' ? (props.distributor?.tierId ?? null) : null
  newPassword.value = ''
  confirmPassword.value = ''
  reparentConfirmOpen.value = false
  // 清退直接进入不可逆确认弹窗；移线需先填写新上级再进入确认弹窗
  terminateConfirmOpen.value = next === 'terminate'
})

function close() {
  if (submitting.value) return
  action.value = null
}

function showError(error: unknown, fallback: string) {
  message.error(error instanceof ApiError ? error.message : fallback)
}

function trimmedReason(): string | undefined {
  const value = reason.value.trim()
  return value || undefined
}

async function runAndClose(type: DistributorActionType, task: () => Promise<unknown>, successText: string) {
  if (!props.distributor || submitting.value) return
  submitting.value = true
  try {
    await task()
    message.success(successText)
    action.value = null
    emit('success', type)
  } catch (error) {
    showError(error, '操作失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}

async function handleReject() {
  const distributor = props.distributor
  if (!distributor) return
  const rejectReason = trimmedReason()
  if (!rejectReason) {
    message.warning('请填写驳回原因')
    return
  }
  await runAndClose(
    'reject',
    () => rejectDistributor(distributor.id, { reason: rejectReason }),
    '已驳回该分销商入驻申请',
  )
}

async function handleFreeze() {
  const distributor = props.distributor
  if (!distributor) return
  await runAndClose('freeze', () => freezeDistributor(distributor.id, { reason: trimmedReason() }), '分销商已冻结')
}

async function handleUnfreeze() {
  const distributor = props.distributor
  if (!distributor) return
  await runAndClose(
    'unfreeze',
    () => unfreezeDistributor(distributor.id, { reason: trimmedReason() }),
    '分销商已解冻',
  )
}

async function handleAdjustTier() {
  const distributor = props.distributor
  if (!distributor) return
  if (targetTierId.value === null) {
    message.warning('请选择目标等级')
    return
  }
  const tierId = targetTierId.value
  await runAndClose(
    'adjustTier',
    () => adjustDistributorTier(distributor.id, { targetTierId: tierId, reason: trimmedReason() }),
    '人工调级成功',
  )
}

async function handleResetPassword() {
  const distributor = props.distributor
  if (!distributor) return
  const password = newPassword.value
  if (password.length < 8 || password.length > 64) {
    message.warning('新密码长度须为 8~64 位')
    return
  }
  if (!/[A-Za-z]/.test(password) || !/\d/.test(password)) {
    message.warning('新密码必须同时包含字母和数字')
    return
  }
  if (password !== confirmPassword.value) {
    message.warning('两次输入的新密码不一致')
    return
  }
  await runAndClose(
    'resetPassword',
    () => resetDistributorPassword(distributor.id, { newPassword: password }),
    '密码已重置，该分销商现有会话已强制下线',
  )
}

function handleReparentNext() {
  const distributor = props.distributor
  if (!distributor) return
  const target = newParentId.value
  if (target === null || !Number.isInteger(Number(target)) || Number(target) < 0) {
    message.warning('请输入大于等于 0 的新上级分销商 ID（0 表示租户根节点）')
    return
  }
  if (Number(target) === Number(distributor.id)) {
    message.warning('新上级不能为分销商自身')
    return
  }
  if (target === distributor.parentId) {
    message.warning('新上级与当前上级相同，无需移线')
    return
  }
  reparentConfirmOpen.value = true
}

async function handleReparentConfirm(payload: DangerConfirmPayload) {
  const distributor = props.distributor
  if (!distributor || newParentId.value === null || submitting.value) return
  submitting.value = true
  try {
    const result = await reparentDistributor(distributor.id, {
      newParentId: newParentId.value,
      reason: payload.reason,
    })
    message.success(`移线成功，受影响子树节点 ${result.affectedSubtreeCount} 个`)
    action.value = null
    emit('success', 'reparent')
  } catch (error) {
    showError(error, '移线失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}

async function handleTerminateConfirm(payload: DangerConfirmPayload) {
  const distributor = props.distributor
  if (!distributor || submitting.value) return
  submitting.value = true
  try {
    // 勾选确认即代表已结清或人工核销结算账户余额与待抵扣欠款，透传 forceClearanceConfirmed
    const result = await terminateDistributor(distributor.id, {
      reason: payload.reason,
      forceClearanceConfirmed: payload.acknowledged,
    })
    message.success(
      result.promotedChildCount > 0
        ? `清退成功，${result.promotedChildCount} 个直属下级已自动上移`
        : '清退成功',
    )
    action.value = null
    emit('success', 'terminate')
  } catch (error) {
    showError(error, '清退失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <!-- 驳回入驻申请 -->
  <a-modal
    :open="action === 'reject'"
    title="驳回分销商入驻申请"
    ok-text="确认驳回"
    cancel-text="取消"
    :confirm-loading="submitting"
    :mask-closable="false"
    :ok-button-props="{ danger: true }"
    @ok="handleReject"
    @cancel="close"
  >
    <p class="modal-tip">驳回原因将留痕并作为该分销商登录时的拒绝原因返回。</p>
    <a-form layout="vertical">
      <a-form-item label="驳回原因" required>
        <a-textarea v-model:value="reason" :rows="3" :maxlength="500" show-count placeholder="请输入驳回原因" />
      </a-form-item>
    </a-form>
  </a-modal>

  <!-- 冻结分销商 -->
  <a-modal
    :open="action === 'freeze'"
    title="冻结分销商"
    ok-text="确认冻结"
    cancel-text="取消"
    :confirm-loading="submitting"
    :mask-closable="false"
    :ok-button-props="{ danger: true }"
    @ok="handleFreeze"
    @cancel="close"
  >
    <p class="modal-tip">冻结后该分销商无法登录且立即下线全部会话，不可产生新归因与提现，历史在途订单仍正常结算。</p>
    <a-form layout="vertical">
      <a-form-item label="冻结原因">
        <a-textarea v-model:value="reason" :rows="3" :maxlength="500" show-count placeholder="选填" />
      </a-form-item>
    </a-form>
  </a-modal>

  <!-- 解冻分销商 -->
  <a-modal
    :open="action === 'unfreeze'"
    title="解冻分销商"
    ok-text="确认解冻"
    cancel-text="取消"
    :confirm-loading="submitting"
    :mask-closable="false"
    @ok="handleUnfreeze"
    @cancel="close"
  >
    <p class="modal-tip">解冻后分销商恢复为正常状态，可重新登录并恢复归因与提现能力。</p>
    <a-form layout="vertical">
      <a-form-item label="解冻原因">
        <a-textarea v-model:value="reason" :rows="3" :maxlength="500" show-count placeholder="选填" />
      </a-form-item>
    </a-form>
  </a-modal>

  <!-- 人工调级 -->
  <a-modal
    :open="action === 'adjustTier'"
    title="人工调级"
    ok-text="确认调级"
    cancel-text="取消"
    :confirm-loading="submitting"
    :mask-closable="false"
    @ok="handleAdjustTier"
    @cancel="close"
  >
    <a-form layout="vertical">
      <a-form-item label="目标等级" required extra="仅影响后续新订单的归因快照，历史订单沿用原快照">
        <a-select v-model:value="targetTierId" placeholder="请选择目标等级" :options="tierOptions" />
      </a-form-item>
      <a-form-item label="调级原因">
        <a-textarea v-model:value="reason" :rows="2" :maxlength="500" show-count placeholder="选填" />
      </a-form-item>
    </a-form>
  </a-modal>

  <!-- 重置密码 -->
  <a-modal
    :open="action === 'resetPassword'"
    title="重置分销商密码"
    ok-text="确认重置"
    cancel-text="取消"
    :confirm-loading="submitting"
    :mask-closable="false"
    :ok-button-props="{ danger: true }"
    @ok="handleResetPassword"
    @cancel="close"
  >
    <p class="modal-tip">重置成功后该分销商全部在线会话将被强制下线。</p>
    <a-form layout="vertical">
      <a-form-item label="新密码" required extra="长度 8~64 位，须同时包含字母和数字">
        <a-input-password v-model:value="newPassword" placeholder="请输入新密码" autocomplete="new-password" />
      </a-form-item>
      <a-form-item label="确认新密码" required>
        <a-input-password
          v-model:value="confirmPassword"
          placeholder="请再次输入新密码"
          autocomplete="new-password"
        />
      </a-form-item>
    </a-form>
  </a-modal>

  <!-- 移线第一步：选择新上级分销商 -->
  <a-modal
    :open="reparentInputOpen"
    title="分销商移线"
    ok-text="下一步"
    cancel-text="取消"
    :mask-closable="false"
    @ok="handleReparentNext"
    @cancel="close"
  >
    <p class="modal-tip">移线将同步移动其下级子树，仅影响后续新订单的归因快照；禁止移成环。</p>
    <a-form layout="vertical">
      <a-form-item label="新上级分销商 ID" required extra="填 0 表示挂靠至租户根节点">
        <a-input-number
          v-model:value="newParentId"
          :min="0"
          :precision="0"
          :controls="false"
          placeholder="请输入新上级分销商 ID"
          class="full-width"
        />
      </a-form-item>
      <p v-if="props.distributor" class="modal-hint">
        当前分销商：{{ props.distributor.distributorNo }}（当前上级分销商 ID：{{ props.distributor.parentId }}）
      </p>
    </a-form>
  </a-modal>

  <!-- 移线第二步：高危二次确认 -->
  <DangerConfirmModal
    v-model:open="reparentOpen"
    title="确认分销商移线"
    :summary="reparentSummary"
    warning="移线将同步移动该分销商的下级子树，仅影响后续新订单的归因快照，历史订单沿用原归因快照；禁止移成环。"
    :require-reason="true"
    reason-label="移线原因"
    reason-placeholder="请输入移线原因"
    confirm-text="确认移线"
    :confirm-loading="submitting"
    @confirm="handleReparentConfirm"
    @cancel="close"
  />

  <!-- 清退：不可逆终态，须确认词 + 勾选确认 + 必填原因 -->
  <DangerConfirmModal
    v-model:open="terminateOpen"
    title="清退分销商"
    :summary="terminateSummary"
    warning="清退为不可逆终态，操作后不可恢复。清退前须结清或人工核销结算账户余额与待抵扣欠款；若存在在途打款将被拒绝，须等待打款终结。清退后其直属下级自动上移挂靠至原有效上级或租户根节点。"
    :require-reason="true"
    reason-label="清退原因"
    reason-placeholder="请输入清退原因"
    confirm-keyword="清退"
    :require-acknowledge="true"
    acknowledge-text="我已知晓清退不可恢复，并确认已结清或人工核销该分销商结算账户余额与待抵扣欠款"
    confirm-text="确认清退"
    :confirm-loading="submitting"
    @confirm="handleTerminateConfirm"
    @cancel="close"
  />
</template>

<style scoped>
.modal-tip {
  margin: 0 0 12px;
  color: #6e6e73;
  font-size: 13px;
  line-height: 20px;
}

.modal-hint {
  margin: 0;
  color: #6e6e73;
  font-size: 12px;
  line-height: 18px;
}

.full-width {
  width: 100%;
}
</style>
