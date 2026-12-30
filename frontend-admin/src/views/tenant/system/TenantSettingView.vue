<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, type UploadFile } from 'element-plus'
import { OfficeBuilding } from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import MoneyText from '@/components/MoneyText.vue'
import PercentText from '@/components/PercentText.vue'
import { ApiError } from '@/api/http'
import {
  fetchTenantBranding,
  fetchTenantSetting,
  updateTenantBranding,
  updateTenantSetting,
  type TenantBrandingView,
  type TenantSettingSnapshot,
  type UpdateTenantSettingRequest,
} from '@/api/systemConfig'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import { hasPermission } from '@/utils/permission'
import { formatBpsToPercent, formatCentsToYuan, parsePercentToBps, parseYuanToCents } from '@/utils/format'
import { DEFAULT_THEME_COLOR, isValidHexColor } from '@/utils/theme'

// 与后端 TenantSettingValidator 边界保持一致
const MIN_SETTLEMENT_WINDOW_DAYS = 1
const MAX_SETTLEMENT_WINDOW_DAYS = 90
const MIN_COMMISSION_DEPTH = 1
const MAX_COMMISSION_DEPTH = 3
const MAX_WITHDRAW_FEE_RATE_BPS = 5000

const YUAN_PATTERN = /^\d+(\.\d{1,2})?$/
const PERCENT_PATTERN = /^\d+(\.\d{1,2})?$/
const MAX_LOGO_BYTES = 300 * 1024
const PRESET_THEME_COLORS = ['#0071e3', '#0f766e', '#b45309', '#7c3aed', '#be123c', '#1d4ed8']

const tenantAuth = useTenantAuthStore()
const canEdit = computed(() => hasPermission(tenantAuth.permissions, 'tenant:setting:write'))

const loading = ref(false)
const saving = ref(false)
const loadError = ref('')
const snapshot = ref<TenantSettingSnapshot | null>(null)

const brandingLoading = ref(false)
const brandingSaving = ref(false)
const brandingError = ref('')
const brandingSnapshot = ref<TenantBrandingView | null>(null)
const brandingForm = reactive({
  tenantName: '',
  logoUrl: '',
  themeColor: DEFAULT_THEME_COLOR,
})
const brandingErrors = reactive({ tenantName: '' })
const isDataLogo = computed(() => brandingForm.logoUrl.startsWith('data:image/'))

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
    ElMessage.success('业务配置已保存')
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '保存业务配置失败，请稍后重试')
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

function applyBrandingSnapshot(next: TenantBrandingView) {
  brandingSnapshot.value = next
  brandingForm.tenantName = next.tenantName ?? ''
  brandingForm.logoUrl = next.logoUrl ?? ''
  brandingForm.themeColor = next.themeColor || DEFAULT_THEME_COLOR
  brandingErrors.tenantName = ''
}

async function loadBranding() {
  brandingLoading.value = true
  brandingError.value = ''
  try {
    applyBrandingSnapshot(await fetchTenantBranding())
  } catch (error) {
    brandingError.value = error instanceof ApiError ? error.message : '加载品牌外观失败，请稍后重试'
  } finally {
    brandingLoading.value = false
  }
}

function handleThemeColorChange(value: string | null) {
  brandingForm.themeColor = value || DEFAULT_THEME_COLOR
}

function resetThemeColor() {
  brandingForm.themeColor = DEFAULT_THEME_COLOR
}

function clearLogo() {
  brandingForm.logoUrl = ''
}

function handleLogoFile(file: UploadFile) {
  const raw = file.raw
  if (!raw) return
  if (!raw.type.startsWith('image/')) {
    ElMessage.warning('请选择图片文件')
    return
  }
  if (raw.size > MAX_LOGO_BYTES) {
    ElMessage.warning('标志图大小不能超过 300KB')
    return
  }
  const reader = new FileReader()
  reader.onload = () => {
    if (typeof reader.result === 'string') {
      brandingForm.logoUrl = reader.result
    }
  }
  reader.onerror = () => ElMessage.error('读取图片失败，请重试')
  reader.readAsDataURL(raw)
}

function resetBranding() {
  if (brandingSnapshot.value) {
    applyBrandingSnapshot(brandingSnapshot.value)
  } else {
    brandingForm.logoUrl = ''
    brandingForm.themeColor = DEFAULT_THEME_COLOR
    brandingErrors.tenantName = ''
  }
}

async function handleSaveBranding() {
  if (!canEdit.value || brandingSaving.value) return
  brandingErrors.tenantName = ''
  const tenantName = brandingForm.tenantName.trim()
  if (!tenantName) {
    brandingErrors.tenantName = '请输入租户名称'
    return
  }
  if (tenantName.length > 128) {
    brandingErrors.tenantName = '租户名称不能超过 128 个字符'
    return
  }
  const themeColor = brandingForm.themeColor.trim() || DEFAULT_THEME_COLOR
  if (!isValidHexColor(themeColor)) {
    ElMessage.warning('主题色格式应为 #RRGGBB')
    return
  }
  const logoUrl = brandingForm.logoUrl.trim()
  if (
    logoUrl &&
    !logoUrl.startsWith('data:image/') &&
    !logoUrl.startsWith('http://') &&
    !logoUrl.startsWith('https://') &&
    !logoUrl.startsWith('/')
  ) {
    ElMessage.warning('标志图地址需为 http(s) 链接、站内路径或上传的图片')
    return
  }
  brandingSaving.value = true
  try {
    const result = await updateTenantBranding({
      tenantName,
      logoUrl: logoUrl || null,
      themeColor,
    })
    applyBrandingSnapshot(result)
    tenantAuth.applyBranding({
      tenantName: result.tenantName,
      tenantLogoUrl: result.logoUrl,
      tenantThemeColor: result.themeColor,
    })
    ElMessage.success('品牌设置已保存并生效')
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '保存品牌设置失败，请稍后重试')
  } finally {
    brandingSaving.value = false
  }
}

onMounted(() => {
  void loadSetting()
  void loadBranding()
})
</script>

<template>
  <div class="tenant-setting-page">
    <PageHeader title="业务配置" subtitle="配置分销审核、分润层级与提现规则，保存后立即对后续业务生效">
      <template #extra>
        <el-button :disabled="loading || saving" @click="handleReset">重置</el-button>
        <el-button v-if="canEdit" type="primary" :loading="saving" :disabled="loading || !snapshot" @click="handleSave">
          保存配置
        </el-button>
      </template>
    </PageHeader>

    <el-alert
      v-if="!canEdit"
      type="info"
      show-icon
      :closable="false"
      class="readonly-tip"
      title="当前账号没有业务配置写权限，仅可查看"
    />

    <div v-loading="loading" class="setting-spin-wrap">
      <el-alert v-if="loadError" type="error" show-icon :closable="false" class="load-error" :title="loadError">
        <div class="alert-action-row">
          <el-button size="small" @click="loadSetting">重试</el-button>
        </div>
      </el-alert>

      <el-form
        v-else
        label-position="top"
        :model="form"
        :disabled="!canEdit"
        class="setting-form"
        @submit.prevent="handleSave"
      >
        <section v-loading="brandingLoading" class="apple-card setting-card branding-card">
          <div class="card-head">
            <div>
              <h2 class="card-title">品牌外观</h2>
              <p class="card-desc">设置租户名称、标志图与主题色，保存后立即应用到当前租户后台。</p>
            </div>
            <div class="card-actions">
              <el-button :disabled="brandingLoading || brandingSaving" @click="resetBranding">重置</el-button>
              <el-button
                v-if="canEdit"
                type="primary"
                :loading="brandingSaving"
                :disabled="brandingLoading"
                @click="handleSaveBranding"
              >
                保存品牌设置
              </el-button>
            </div>
          </div>

          <el-alert
            v-if="brandingError"
            type="error"
            show-icon
            :closable="false"
            class="load-error"
            :title="brandingError"
          >
            <div class="alert-action-row">
              <el-button size="small" @click="loadBranding">重试</el-button>
            </div>
          </el-alert>

          <div class="branding-grid">
            <el-form-item label="租户名称" :error="brandingErrors.tenantName || undefined">
              <el-input v-model="brandingForm.tenantName" maxlength="128" show-word-limit placeholder="请输入租户名称" />
            </el-form-item>
            <el-form-item label="主题色">
              <div class="theme-color-row">
                <el-color-picker
                  :model-value="brandingForm.themeColor"
                  :predefine="PRESET_THEME_COLORS"
                  :disabled="!canEdit"
                  @update:model-value="handleThemeColorChange"
                />
                <el-input v-model="brandingForm.themeColor" class="theme-color-input" placeholder="#0071e3" />
                <el-button link type="primary" :disabled="!canEdit" @click="resetThemeColor">恢复默认</el-button>
              </div>
            </el-form-item>
          </div>

          <el-form-item label="标志图">
            <div class="logo-editor">
              <div class="logo-preview">
                <img v-if="brandingForm.logoUrl" :src="brandingForm.logoUrl" alt="租户标志预览" />
                <el-icon v-else><OfficeBuilding /></el-icon>
              </div>
              <div class="logo-controls">
                <div class="logo-actions">
                  <el-upload
                    :show-file-list="false"
                    :auto-upload="false"
                    :disabled="!canEdit"
                    accept="image/png,image/jpeg,image/gif,image/webp,image/svg+xml"
                    :on-change="handleLogoFile"
                  >
                    <el-button :disabled="!canEdit">上传图片</el-button>
                  </el-upload>
                  <el-button v-if="brandingForm.logoUrl" :disabled="!canEdit" @click="clearLogo">清除</el-button>
                </div>
                <el-input
                  v-if="!isDataLogo"
                  v-model="brandingForm.logoUrl"
                  placeholder="或填写图片 URL（https://... 或 /tenant-logos/...）"
                />
                <div v-else class="form-hint">已上传本地图片（Base64 存储，建议不超过 300KB）</div>
                <div class="form-hint">支持 PNG / JPEG / GIF / WebP / SVG，上传大小不超过 300KB</div>
              </div>
            </div>
          </el-form-item>
        </section>

        <section class="apple-card setting-card">
          <h2 class="card-title">分销与分润开关</h2>
          <p class="card-desc">控制分销商入驻审核方式及自购订单是否参与分润。</p>
          <div class="switch-grid">
            <el-form-item label="自动审核分销商" class="switch-item">
              <el-switch v-model="form.autoApproveDistributor" />
              <span class="switch-hint">
                {{ form.autoApproveDistributor ? '开启：新申请分销商自动通过审核' : '关闭：新申请分销商需人工审核' }}
              </span>
            </el-form-item>
            <el-form-item label="自购返佣" class="switch-item">
              <el-switch v-model="form.selfPurchaseCommission" />
              <span class="switch-hint">
                {{ form.selfPurchaseCommission ? '开启：分销商自购订单计入分润' : '关闭：分销商自购订单不计入分润' }}
              </span>
            </el-form-item>
          </div>
        </section>

        <section class="apple-card setting-card">
          <h2 class="card-title">售后期与分润层级</h2>
          <p class="card-desc">售后期结束后订单分润方可结算；最大层级限制分润规则可配置的深度。</p>
          <div class="field-grid">
            <el-form-item label="售后期（天）" :error="errors.settlementWindowDays || undefined">
              <el-input-number
                v-model="form.settlementWindowDays"
                :min="MIN_SETTLEMENT_WINDOW_DAYS"
                :max="MAX_SETTLEMENT_WINDOW_DAYS"
                :precision="0"
                :step="1"
                class="full-width"
              >
                <template #suffix>天</template>
              </el-input-number>
              <div v-if="!errors.settlementWindowDays" class="form-hint">
                下单后 T+N 天进入可结算，允许 {{ MIN_SETTLEMENT_WINDOW_DAYS }}~{{ MAX_SETTLEMENT_WINDOW_DAYS }} 天
              </div>
            </el-form-item>

            <el-form-item label="最大分润层级" :error="errors.maxCommissionDepth || undefined">
              <el-input-number
                v-model="form.maxCommissionDepth"
                :min="MIN_COMMISSION_DEPTH"
                :max="MAX_COMMISSION_DEPTH"
                :precision="0"
                :step="1"
                class="full-width"
              >
                <template #suffix>级</template>
              </el-input-number>
              <div v-if="!errors.maxCommissionDepth" class="form-hint">
                允许 {{ MIN_COMMISSION_DEPTH }}~{{ MAX_COMMISSION_DEPTH }} 级分润层级
              </div>
            </el-form-item>
          </div>
        </section>

        <section class="apple-card setting-card">
          <h2 class="card-title">提现规则</h2>
          <p class="card-desc">设置分销商申请提现的最低金额、手续费率以及免人工审核的自动审批额度。</p>
          <div class="field-grid field-grid-3">
            <el-form-item label="最低提现金额" :error="errors.withdrawMinAmountYuan || undefined">
              <el-input v-model="form.withdrawMinAmountYuan" placeholder="0.00">
                <template #prepend>¥</template>
              </el-input>
              <div v-if="!errors.withdrawMinAmountYuan" class="form-hint">不低于 0 元，最多 2 位小数</div>
            </el-form-item>

            <el-form-item label="提现手续费率" :error="errors.withdrawFeeRatePercent || undefined">
              <el-input v-model="form.withdrawFeeRatePercent" placeholder="0.00">
                <template #append>%</template>
              </el-input>
              <div v-if="!errors.withdrawFeeRatePercent" class="form-hint">万分比换算为百分比展示，上限 50.00%</div>
            </el-form-item>

            <el-form-item label="自动审核额度上限" :error="errors.withdrawAutoApproveLimitYuan || undefined">
              <el-input v-model="form.withdrawAutoApproveLimitYuan" placeholder="0.00">
                <template #prepend>¥</template>
              </el-input>
              <div v-if="!errors.withdrawAutoApproveLimitYuan" class="form-hint">
                不超该额度的提现自动通过，0 表示全部人工审核
              </div>
            </el-form-item>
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
      </el-form>
    </div>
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

.alert-action-row {
  margin-top: 8px;
}

.setting-spin-wrap {
  min-height: 120px;
}

.setting-form {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.setting-card {
  padding: 18px 20px;
}

.card-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.card-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.branding-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px 24px;
}

.branding-grid :deep(.el-form-item) {
  margin-bottom: 0;
}

.theme-color-row {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
}

.theme-color-input {
  flex: 1;
  min-width: 110px;
}

.logo-editor {
  display: flex;
  align-items: flex-start;
  gap: 16px;
  width: 100%;
}

.logo-preview {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  width: 56px;
  height: 56px;
  border: 1px solid var(--apple-border);
  border-radius: var(--apple-radius);
  background: var(--apple-bg-layout);
  color: var(--apple-text-tertiary);
  font-size: 24px;
  overflow: hidden;
}

.logo-preview img {
  width: 100%;
  height: 100%;
  object-fit: contain;
}

.logo-controls {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 8px;
  min-width: 0;
}

.logo-actions {
  display: flex;
  align-items: center;
  gap: 8px;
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

.switch-item :deep(.el-form-item__content) {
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

.field-grid :deep(.el-form-item) {
  margin-bottom: 0;
}

.full-width {
  width: 100%;
}

.form-hint {
  width: 100%;
  margin-top: 4px;
  color: var(--apple-text-secondary);
  font-size: 12px;
  line-height: 18px;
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
