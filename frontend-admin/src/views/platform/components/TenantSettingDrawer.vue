<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { message } from 'ant-design-vue'
import {
  getTenantSetting,
  updateTenantSetting,
  type TenantDetailView,
  type TenantSettingRequest,
  type TenantSettingSnapshot,
} from '@/api/platform'
import { ApiError } from '@/api/http'
import { formatBpsToPercent, formatCentsToYuan, parsePercentToBps, parseYuanToCents } from '@/utils/format'

interface Props {
  /** 目标租户 */
  tenant: TenantDetailView | null
}

const props = defineProps<Props>()

const emit = defineEmits<{
  saved: [setting: TenantSettingSnapshot]
}>()

const open = defineModel<boolean>('open', { required: true })

const form = reactive({
  autoApproveDistributor: false,
  selfPurchaseCommission: false,
  settlementWindowDays: 1,
  maxCommissionDepth: 1,
  withdrawMinAmountYuan: '',
  withdrawFeeRatePercent: '',
  withdrawAutoApproveLimitYuan: '',
})

const loading = ref(false)
const submitting = ref(false)
const original = ref<TenantSettingSnapshot | null>(null)

const title = computed(() =>
  props.tenant ? `业务配置快照 · ${props.tenant.tenantName}` : '业务配置快照',
)

function fillForm(setting: TenantSettingSnapshot) {
  form.autoApproveDistributor = setting.autoApproveDistributor
  form.selfPurchaseCommission = setting.selfPurchaseCommission
  form.settlementWindowDays = setting.settlementWindowDays
  form.maxCommissionDepth = setting.maxCommissionDepth
  form.withdrawMinAmountYuan = formatCentsToYuan(setting.withdrawMinAmount)
  form.withdrawFeeRatePercent = formatBpsToPercent(setting.withdrawFeeRateBps).replace('%', '')
  form.withdrawAutoApproveLimitYuan = formatCentsToYuan(setting.withdrawAutoApproveLimit)
}

async function loadSetting() {
  if (!props.tenant) return
  loading.value = true
  try {
    const setting = await getTenantSetting(props.tenant.id)
    original.value = setting
    fillForm(setting)
  } catch (error) {
    message.error(error instanceof ApiError ? error.message : '加载业务配置失败')
  } finally {
    loading.value = false
  }
}

watch(
  () => [open.value, props.tenant?.id] as const,
  ([isOpen]) => {
    if (!isOpen) {
      original.value = null
      return
    }
    original.value = null
    void loadSetting()
  },
)

const MONEY_PATTERN = /^-?\d+(\.\d{1,2})?$/
const PERCENT_PATTERN = /^-?\d+(\.\d{1,2})?$/

/** 精确校验并把元/百分比文本转为整型分/万分比 */
function parseMoney(input: string): number | null {
  const text = input.trim()
  if (!MONEY_PATTERN.test(text)) return null
  return parseYuanToCents(text)
}

function parseRate(input: string): number | null {
  const text = input.trim()
  if (!PERCENT_PATTERN.test(text)) return null
  return parsePercentToBps(text)
}

async function handleSubmit() {
  if (!props.tenant) return
  const withdrawMinAmount = parseMoney(form.withdrawMinAmountYuan)
  if (withdrawMinAmount === null || withdrawMinAmount < 0) {
    message.warning('提现最低金额需为不小于 0 的金额，最多两位小数')
    return
  }
  const withdrawFeeRateBps = parseRate(form.withdrawFeeRatePercent)
  if (withdrawFeeRateBps === null || withdrawFeeRateBps < 0 || withdrawFeeRateBps > 5000) {
    message.warning('提现手续费率需在 0% 到 50% 之间，最多两位小数')
    return
  }
  const withdrawAutoApproveLimit = parseMoney(form.withdrawAutoApproveLimitYuan)
  if (withdrawAutoApproveLimit === null || withdrawAutoApproveLimit < 0) {
    message.warning('提现自动审核上限需为不小于 0 的金额，最多两位小数')
    return
  }
  if (
    !Number.isInteger(form.settlementWindowDays) ||
    form.settlementWindowDays < 1 ||
    form.settlementWindowDays > 90
  ) {
    message.warning('结算窗口天数需为 1 到 90 的整数')
    return
  }
  if (
    !Number.isInteger(form.maxCommissionDepth) ||
    form.maxCommissionDepth < 1 ||
    form.maxCommissionDepth > 3
  ) {
    message.warning('最大分润层级需为 1 到 3 的整数')
    return
  }

  const payload: TenantSettingRequest = {
    autoApproveDistributor: form.autoApproveDistributor,
    selfPurchaseCommission: form.selfPurchaseCommission,
    settlementWindowDays: form.settlementWindowDays,
    maxCommissionDepth: form.maxCommissionDepth,
    withdrawMinAmount,
    withdrawFeeRateBps,
    withdrawAutoApproveLimit,
  }

  submitting.value = true
  try {
    const saved = await updateTenantSetting(props.tenant.id, payload)
    original.value = saved
    fillForm(saved)
    message.success('业务配置快照已保存')
    open.value = false
    emit('saved', saved)
  } catch (error) {
    message.error(error instanceof ApiError ? error.message : '保存业务配置失败')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <a-drawer v-model:open="open" :title="title" :width="640" :destroy-on-close="true" :mask-closable="false">
    <a-spin :spinning="loading">
      <a-form v-if="original" layout="vertical" :model="form" @submit.prevent="handleSubmit">
        <a-form-item label="分销商自动审核通过">
          <a-switch v-model:checked="form.autoApproveDistributor" />
        </a-form-item>
        <a-form-item label="自购是否计佣金">
          <a-switch v-model:checked="form.selfPurchaseCommission" />
        </a-form-item>
        <a-form-item label="结算窗口天数" name="settlementWindowDays" required>
          <a-input-number v-model:value="form.settlementWindowDays" :min="1" :max="90" :precision="0" />
          <div class="form-hint">取值范围 1 - 90 天</div>
        </a-form-item>
        <a-form-item label="最大分润层级" name="maxCommissionDepth" required>
          <a-input-number v-model:value="form.maxCommissionDepth" :min="1" :max="3" :precision="0" />
          <div class="form-hint">取值范围 1 - 3 级</div>
        </a-form-item>
        <a-form-item label="提现最低金额（元）" name="withdrawMinAmountYuan" required>
          <a-input v-model:value="form.withdrawMinAmountYuan" placeholder="例如 100.00" suffix="元" />
        </a-form-item>
        <a-form-item label="提现手续费率（%）" name="withdrawFeeRatePercent" required>
          <a-input v-model:value="form.withdrawFeeRatePercent" placeholder="例如 0.50" suffix="%" />
          <div class="form-hint">取值范围 0% - 50%，提交时按万分比精确换算</div>
        </a-form-item>
        <a-form-item label="提现自动审核上限（元）" name="withdrawAutoApproveLimitYuan" required>
          <a-input v-model:value="form.withdrawAutoApproveLimitYuan" placeholder="例如 1000.00" suffix="元" />
          <div class="form-hint">0 表示不自动审核</div>
        </a-form-item>
      </a-form>
    </a-spin>

    <template #footer>
      <div class="drawer-footer">
        <a-button @click="open = false">取消</a-button>
        <a-button type="primary" :loading="submitting" :disabled="!original" @click="handleSubmit">
          保存配置
        </a-button>
      </div>
    </template>
  </a-drawer>
</template>

<style scoped>
.form-hint {
  margin-top: 4px;
  color: var(--apple-text-secondary);
  font-size: 12px;
  line-height: 18px;
}

.drawer-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
</style>
