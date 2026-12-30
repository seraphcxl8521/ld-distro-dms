<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import type { FormInstance, FormRules } from 'element-plus'
import type { TierSaveParams, TierView, UpgradeMatchMode } from '@/api/tier'
import { formatCentsToYuan, parseYuanToCents } from '@/utils/format'

interface Props {
  /** 编辑目标；为空表示新建 */
  tier?: TierView | null
  submitting?: boolean
}

const props = withDefaults(defineProps<Props>(), {
  tier: null,
  submitting: false,
})

const emit = defineEmits<{
  submit: [payload: TierSaveParams]
}>()

const open = defineModel<boolean>('open', { required: true })

interface FormState {
  tierCode: string
  tierName: string
  tierLevel: number | null
  matchMode: UpgradeMatchMode
  minSettledSalesAmount: string
  minSettledOrderCount: number | null
  minDirectActiveCount: number | null
}

const formRef = ref<FormInstance>()

const form = reactive<FormState>({
  tierCode: '',
  tierName: '',
  tierLevel: null,
  matchMode: 'ALL',
  minSettledSalesAmount: '',
  minSettledOrderCount: null,
  minDirectActiveCount: null,
})

const rules: FormRules = {
  tierCode: [{ required: true, message: '请输入等级编码', trigger: 'blur' }],
  tierName: [{ required: true, message: '请输入等级名称', trigger: 'blur' }],
  tierLevel: [{ required: true, message: '请输入等级数值', trigger: 'change' }],
}

const isEdit = () => Boolean(props.tier)

function fillForm(tier: TierView | null) {
  if (tier) {
    form.tierCode = tier.tierCode
    form.tierName = tier.tierName
    form.tierLevel = tier.tierLevel
    form.matchMode = tier.upgradeRule?.matchMode ?? 'ALL'
    const sales = tier.upgradeRule?.minSettledSalesAmount
    form.minSettledSalesAmount = sales && sales > 0 ? formatCentsToYuan(sales) : ''
    form.minSettledOrderCount = tier.upgradeRule?.minSettledOrderCount ?? null
    form.minDirectActiveCount = tier.upgradeRule?.minDirectActiveCount ?? null
    return
  }
  form.tierCode = ''
  form.tierName = ''
  form.tierLevel = null
  form.matchMode = 'ALL'
  form.minSettledSalesAmount = ''
  form.minSettledOrderCount = null
  form.minDirectActiveCount = null
}

watch(open, (value) => {
  if (!value) return
  fillForm(props.tier)
  formRef.value?.clearValidate()
})

function positiveOrNull(value: number | null | undefined): number | null {
  if (value === null || value === undefined || !Number.isFinite(Number(value))) return null
  const num = Number(value)
  return num > 0 ? Math.trunc(num) : null
}

function serializeRule(): string {
  const salesCents = form.minSettledSalesAmount.trim() ? parseYuanToCents(form.minSettledSalesAmount) : 0
  const rule = {
    matchMode: form.matchMode,
    minSettledSalesAmount: salesCents > 0 ? salesCents : null,
    minSettledOrderCount: positiveOrNull(form.minSettledOrderCount),
    minDirectActiveCount: positiveOrNull(form.minDirectActiveCount),
  }
  return JSON.stringify(rule)
}

async function handleSubmit() {
  const instance = formRef.value
  if (instance) {
    try {
      await instance.validate()
    } catch {
      return
    }
  }
  emit('submit', {
    tierCode: form.tierCode.trim(),
    tierName: form.tierName.trim(),
    tierLevel: Number(form.tierLevel),
    upgradeRule: serializeRule(),
  })
}
</script>

<template>
  <el-drawer
    v-model="open"
    :title="isEdit() ? '编辑分销商等级' : '新建分销商等级'"
    size="520px"
    :close-on-click-modal="false"
    destroy-on-close
  >
    <el-form
      ref="formRef"
      :model="form"
      :rules="rules"
      label-position="top"
      @submit.prevent="handleSubmit"
    >
      <el-form-item label="等级编码" prop="tierCode">
        <el-input v-model="form.tierCode" placeholder="如 T1，租户内唯一" :maxlength="32" />
      </el-form-item>
      <el-form-item label="等级名称" prop="tierName">
        <el-input v-model="form.tierName" placeholder="请输入等级名称" :maxlength="64" />
      </el-form-item>
      <el-form-item label="等级数值" prop="tierLevel">
        <el-input-number v-model="form.tierLevel" :min="1" :precision="0" style="width: 100%" />
        <div class="form-hint">等级数值须大于等于 1 且在租户内唯一</div>
      </el-form-item>

      <el-divider content-position="left">晋升条件</el-divider>
      <el-form-item label="匹配模式">
        <el-radio-group v-model="form.matchMode">
          <el-radio-button value="ALL">全部条件满足</el-radio-button>
          <el-radio-button value="ANY">任一条件满足</el-radio-button>
        </el-radio-group>
      </el-form-item>
      <el-form-item label="最低已结算销售金额（元）" prop="minSettledSalesAmount">
        <el-input
          v-model="form.minSettledSalesAmount"
          placeholder="如 10000.00"
          :maxlength="20"
        >
          <template #prepend>¥</template>
        </el-input>
        <div class="form-hint">留空或填 0 表示不限制</div>
      </el-form-item>
      <el-form-item label="最低已结算订单数" prop="minSettledOrderCount">
        <el-input-number v-model="form.minSettledOrderCount" :min="0" :precision="0" style="width: 100%" />
        <div class="form-hint">留空或填 0 表示不限制</div>
      </el-form-item>
      <el-form-item label="最低直推有效分销商数" prop="minDirectActiveCount">
        <el-input-number v-model="form.minDirectActiveCount" :min="0" :precision="0" style="width: 100%" />
        <div class="form-hint">留空或填 0 表示不限制</div>
      </el-form-item>
      <el-alert type="info" :closable="false" show-icon title="全部条件均未配置时不会触发自动晋升。" />
    </el-form>

    <template #footer>
      <div class="drawer-footer">
        <el-button @click="open = false">取消</el-button>
        <el-button type="primary" :loading="props.submitting" @click="handleSubmit">
          {{ isEdit() ? '保存' : '新建' }}
        </el-button>
      </div>
    </template>
  </el-drawer>
</template>

<style scoped>
.drawer-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.form-hint {
  color: var(--apple-text-secondary);
  font-size: 12px;
  line-height: 18px;
}
</style>
