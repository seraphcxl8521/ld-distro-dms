<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { message } from 'ant-design-vue'
import PageHeader from '@/components/PageHeader.vue'
import MoneyText from '@/components/MoneyText.vue'
import PercentText from '@/components/PercentText.vue'
import { ApiError } from '@/api/http'
import {
  fetchTenantSetting,
  updateTenantSetting,
  type TenantSettingSnapshot,
  type UpdateTenantSettingRequest,
} from '@/api/systemConfig'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import { hasPermission } from '@/utils/permission'
import { formatBpsToPercent, formatCentsToYuan, parsePercentToBps, parseYuanToCents } from '@/utils/format'

// 与后端 TenantSettingValidator 边界保持一致
const MIN_SETTLEMENT_WINDOW_DAYS = 1
const MAX_SETTLEMENT_WINDOW_DAYS = 90
const MIN_COMMISSION_DEPTH = 1
const MAX_COMMISSION_DEPTH = 3
const MAX_WITHDRAW_FEE_RATE_BPS = 5000

const YUAN_PATTERN = /^\d+(\.\d{1,2})?$/
const PERCENT_PATTERN = /^\d+(\.\d{1,2})?$/

const tenantAuth = useTenantAuthStore()
const canEdit = computed(() => hasPermission(tenantAuth.permissions, 'tenant:setting:write'))

const loading = ref(false)
const saving = ref(false)
const loadError = ref('')
const snapshot = ref<TenantSettingSnapshot | null>(null)

const form = reactive({
  autoApproveDistributor: false,
  selfPurchaseCommission: false,
  settlementWindowDays: 7,
  maxCommissionDepth: 2,
  withdrawMinAmountYuan: '0.00',
  withdrawFeeRatePercent: '0.00',
  withdrawAutoApproveLimitYuan: '0.00',
})

const errors = reactive({
  settlementWindowDays: '',
  maxCommissionDepth: '',
  withdrawMinAmountYuan: '',
  withdrawFeeRatePercent: '',
  withdrawAutoApproveLimitYuan: '',
})

function applySnapshot(next: TenantSettingSnapshot) {
  snapshot.value = next
  form.autoApproveDistributor = next.autoApproveDistributor
  form.selfPurchaseCommission = next.selfPurchaseCommission
  form.settlementWindowDays = next.settlementWindowDays
  form.maxCommissionDepth = next.maxCommissionDepth
  form.withdrawMinAmountYuan = formatCentsToYuan(next.withdrawMinAmount)
  form.withdrawFeeRatePercent = formatBpsToPercent(next.withdrawFeeRateBps).replace('%', '')
  form.withdrawAutoApproveLimitYuan = formatCentsToYuan(next.withdrawAutoApproveLimit)
  clearErrors()
}

function clearErrors() {
  errors.settlementWindowDays = ''
  errors.maxCommissionDepth = ''
  errors.withdrawMinAmountYuan = ''
  errors.withdrawFeeRatePercent = ''
  errors.withdrawAutoApproveLimitYuan = ''
}

async function loadSetting() {
  loading.value = true
  loadError.value = ''
  try {
    applySnapshot(await fetchTenantSetting())
  } catch (error) {
    loadError.value = error instanceof ApiError ? error.message : '加载业务配置失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

function validateForm(): UpdateTenantSettingRequest | null {
  clearErrors()
  let valid = true

  const days = form.settlementWindowDays
  if (!Number.isInteger(days) || days < MIN_SETTLEMENT_WINDOW_DAYS || days > MAX_SETTLEMENT_WINDOW_DAYS) {
    errors.settlementWindowDays = `售后期须为 ${MIN_SETTLEMENT_WINDOW_DAYS}~${MAX_SETTLEMENT_WINDOW_DAYS} 天`
    valid = false
  }

  const depth = form.maxCommissionDepth
  if (!Number.isInteger(depth) || depth < MIN_COMMISSION_DEPTH || depth > MAX_COMMISSION_DEPTH) {
    errors.maxCommissionDepth = `最大层级须为 ${MIN_COMMISSION_DEPTH}~${MAX_COMMISSION_DEPTH} 级`
    valid = false
  }

  const minAmountText = form.withdrawMinAmountYuan.trim()
  if (!YUAN_PATTERN.test(minAmountText)) {
    errors.withdrawMinAmountYuan = '请输入不小于 0 的金额，最多 2 位小数'
    valid = false
  }

  const feeRateText = form.withdrawFeeRatePercent.trim()
  if (!PERCENT_PATTERN.test(feeRateText)) {
    errors.withdrawFeeRatePercent = '请输入 0~50 之间的百分比，最多 2 位小数'
    valid = false
  } else if (parsePercentToBps(feeRateText) > MAX_WITHDRAW_FEE_RATE_BPS) {
    errors.withdrawFeeRatePercent = '提现手续费率不能超过 50.00%'
    valid = false
  }

  const autoLimitText = form.withdrawAutoApproveLimitYuan.trim()
  if (!YUAN_PATTERN.test(autoLimitText)) {
    errors.withdrawAutoApproveLimitYuan = '请输入不小于 0 的金额，最多 2 位小数'
    valid = false
  }

  if (!valid) return null

  return {
    autoApproveDistributor: form.autoApproveDistributor,
    selfPurchaseCommission: form.selfPurchaseCommission,
    settlementWindowDays: days,
    maxCommissionDepth: depth,
    withdrawMinAmount: parseYuanToCents(minAmountText),
    withdrawFeeRateBps: parsePercentToBps(feeRateText),
    withdrawAutoApproveLimit: parseYuanToCents(autoLimitText),
  }
}

async function handleSave() {
  if (!canEdit.value || saving.value) return
  const payload = validateForm()
  if (!payload) return
  saving.value = true
  try {
    applySnapshot(await updateTenantSetting(payload))
    message.success('业务配置已保存')
  } catch (error) {
    message.error(error instanceof ApiError ? error.message : '保存业务配置失败，请稍后重试')
  } finally {
    saving.value = false
  }
}

function handleReset() {
  if (snapshot.value) {
    applySnapshot(snapshot.value)
  } else {
    clearErrors()
  }
}

onMounted(() => {
  void loadSetting()
})
</script>

<template>
  <div class="tenant-setting-page">
    <PageHeader title="业务配置" subtitle="配置分销审核、分润层级与提现规则，保存后立即对后续业务生效">
      <template #extra>
        <a-button :disabled="loading || saving" @click="handleReset">重置</a-button>
        <a-button v-if="canEdit" type="primary" :loading="saving" :disabled="loading || !snapshot" @click="handleSave">
          保存配置
        </a-button>
      </template>
    </PageHeader>

    <a-alert v-if="!canEdit" type="info" show-icon class="readonly-tip" message="当前账号没有业务配置写权限，仅可查看" />

    <a-spin :spinning="loading">
      <a-alert
        v-if="loadError"
        type="error"
        show-icon
        class="load-error"
        :message="loadError"
        :description="undefined"
      >
        <template #action>
          <a-button size="small" @click="loadSetting">重试</a-button>
        </template>
      </a-alert>

      <a-form
        v-else
        layout="vertical"
        :model="form"
        :disabled="!canEdit"
        class="setting-form"
        @submit.prevent="handleSave"
      >
        <section class="apple-card setting-card">
          <h2 class="card-title">分销与分润开关</h2>
          <p class="card-desc">控制分销商入驻审核方式及自购订单是否参与分润。</p>
          <div class="switch-grid">
            <a-form-item label="自动审核分销商" class="switch-item">
              <a-switch v-model:checked="form.autoApproveDistributor" />
              <span class="switch-hint">
                {{ form.autoApproveDistributor ? '开启：新申请分销商自动通过审核' : '关闭：新申请分销商需人工审核' }}
              </span>
            </a-form-item>
            <a-form-item label="自购返佣" class="switch-item">
              <a-switch v-model:checked="form.selfPurchaseCommission" />
              <span class="switch-hint">
                {{ form.selfPurchaseCommission ? '开启：分销商自购订单计入分润' : '关闭：分销商自购订单不计入分润' }}
              </span>
            </a-form-item>
          </div>
        </section>

        <section class="apple-card setting-card">
          <h2 class="card-title">售后期与分润层级</h2>
          <p class="card-desc">售后期结束后订单分润方可结算；最大层级限制分润规则可配置的深度。</p>
          <div class="field-grid">
            <a-form-item
              label="售后期（天）"
              :validate-status="errors.settlementWindowDays ? 'error' : undefined"
              :help="errors.settlementWindowDays || `下单后 T+N 天进入可结算，允许 ${MIN_SETTLEMENT_WINDOW_DAYS}~${MAX_SETTLEMENT_WINDOW_DAYS} 天`"
            >
              <a-input-number
                v-model:value="form.settlementWindowDays"
                :min="MIN_SETTLEMENT_WINDOW_DAYS"
                :max="MAX_SETTLEMENT_WINDOW_DAYS"
                :precision="0"
                :step="1"
                addon-after="天"
                class="full-width"
              />
            </a-form-item>

            <a-form-item
              label="最大分润层级"
              :validate-status="errors.maxCommissionDepth ? 'error' : undefined"
              :help="errors.maxCommissionDepth || `允许 ${MIN_COMMISSION_DEPTH}~${MAX_COMMISSION_DEPTH} 级分润层级`"
            >
              <a-input-number
                v-model:value="form.maxCommissionDepth"
                :min="MIN_COMMISSION_DEPTH"
                :max="MAX_COMMISSION_DEPTH"
                :precision="0"
                :step="1"
                addon-after="级"
                class="full-width"
              />
            </a-form-item>
          </div>
        </section>

        <section class="apple-card setting-card">
          <h2 class="card-title">提现规则</h2>
          <p class="card-desc">设置分销商申请提现的最低金额、手续费率以及免人工审核的自动审批额度。</p>
          <div class="field-grid field-grid-3">
            <a-form-item
              label="最低提现金额"
              :validate-status="errors.withdrawMinAmountYuan ? 'error' : undefined"
              :help="errors.withdrawMinAmountYuan || '不低于 0 元，最多 2 位小数'"
            >
              <a-input v-model:value="form.withdrawMinAmountYuan" addon-before="¥" placeholder="0.00" />
            </a-form-item>

            <a-form-item
              label="提现手续费率"
              :validate-status="errors.withdrawFeeRatePercent ? 'error' : undefined"
              :help="errors.withdrawFeeRatePercent || '万分比换算为百分比展示，上限 50.00%'"
            >
              <a-input v-model:value="form.withdrawFeeRatePercent" addon-after="%" placeholder="0.00" />
            </a-form-item>

            <a-form-item
              label="自动审核额度上限"
              :validate-status="errors.withdrawAutoApproveLimitYuan ? 'error' : undefined"
              :help="errors.withdrawAutoApproveLimitYuan || '不超该额度的提现自动通过，0 表示全部人工审核'"
            >
              <a-input v-model:value="form.withdrawAutoApproveLimitYuan" addon-before="¥" placeholder="0.00" />
            </a-form-item>
          </div>
        </section>

        <section v-if="snapshot" class="apple-card setting-card">
          <h2 class="card-title">当前生效配置摘要</h2>
          <dl class="summary-grid">
            <div class="summary-item">
              <dt>自动审核分销商</dt>
              <dd>{{ snapshot.autoApproveDistributor ? '开启' : '关闭' }}</dd>
            </div>
            <div class="summary-item">
              <dt>自购返佣</dt>
              <dd>{{ snapshot.selfPurchaseCommission ? '开启' : '关闭' }}</dd>
            </div>
            <div class="summary-item">
              <dt>售后期</dt>
              <dd class="tabular-nums">T+{{ snapshot.settlementWindowDays }} 天</dd>
            </div>
            <div class="summary-item">
              <dt>最大分润层级</dt>
              <dd class="tabular-nums">{{ snapshot.maxCommissionDepth }} 级</dd>
            </div>
            <div class="summary-item">
              <dt>最低提现金额</dt>
              <dd><MoneyText :cents="snapshot.withdrawMinAmount" :colorize="false" /></dd>
            </div>
            <div class="summary-item">
              <dt>提现手续费率</dt>
              <dd><PercentText :bps="snapshot.withdrawFeeRateBps" /></dd>
            </div>
            <div class="summary-item">
              <dt>自动审核额度上限</dt>
              <dd><MoneyText :cents="snapshot.withdrawAutoApproveLimit" :colorize="false" /></dd>
            </div>
          </dl>
        </section>
      </a-form>
    </a-spin>
  </div>
</template>

<style scoped>
.tenant-setting-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.readonly-tip,
.load-error {
  margin-bottom: 12px;
}

.setting-form {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.setting-card {
  padding: 18px 20px;
}

.card-title {
  margin: 0;
  color: var(--apple-text);
  font-size: 15px;
  font-weight: 600;
  line-height: 22px;
}

.card-desc {
  margin: 4px 0 16px;
  color: var(--apple-text-secondary);
  font-size: 13px;
  line-height: 20px;
}

.switch-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(260px, 1fr));
  gap: 16px 24px;
}

.switch-item {
  margin-bottom: 0;
}

.switch-item :deep(.ant-form-item-control-input-content) {
  display: flex;
  align-items: center;
  gap: 10px;
}

.switch-hint {
  color: var(--apple-text-secondary);
  font-size: 13px;
  line-height: 20px;
}

.field-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px 24px;
}

.field-grid-3 {
  grid-template-columns: repeat(3, minmax(0, 1fr));
}

.field-grid :deep(.ant-form-item) {
  margin-bottom: 0;
}

.full-width {
  width: 100%;
}

.summary-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
  gap: 12px 24px;
  margin: 12px 0 0;
}

.summary-item {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.summary-item dt {
  color: var(--apple-text-secondary);
  font-size: 12px;
  line-height: 18px;
}

.summary-item dd {
  margin: 0;
  color: var(--apple-text);
  font-size: 14px;
  font-weight: 500;
  line-height: 22px;
}
</style>
