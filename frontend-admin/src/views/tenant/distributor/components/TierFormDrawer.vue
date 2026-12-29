<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import type { FormInstance } from 'ant-design-vue'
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

const rules = {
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
    await instance.validate()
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
  <a-drawer
    v-model:open="open"
    :title="isEdit() ? '编辑分销商等级' : '新建分销商等级'"
    :width="520"
    :mask-closable="false"
    destroy-on-close
  >
    <a-form ref="formRef" :model="form" :rules="rules" layout="vertical" @finish="handleSubmit">
      <a-form-item label="等级编码" name="tierCode">
        <a-input v-model:value="form.tierCode" placeholder="如 T1，租户内唯一" :maxlength="32" />
      </a-form-item>
      <a-form-item label="等级名称" name="tierName">
        <a-input v-model:value="form.tierName" placeholder="请输入等级名称" :maxlength="64" />
      </a-form-item>
      <a-form-item label="等级数值" name="tierLevel" extra="等级数值须大于等于 1 且在租户内唯一">
        <a-input-number v-model:value="form.tierLevel" :min="1" :precision="0" style="width: 100%" />
      </a-form-item>

      <a-divider orientation="left">晋升条件</a-divider>
      <a-form-item label="匹配模式">
        <a-radio-group v-model:value="form.matchMode">
          <a-radio-button value="ALL">全部条件满足</a-radio-button>
          <a-radio-button value="ANY">任一条件满足</a-radio-button>
        </a-radio-group>
      </a-form-item>
      <a-form-item label="最低已结算销售金额（元）" name="minSettledSalesAmount" extra="留空或填 0 表示不限制">
        <a-input
          v-model:value="form.minSettledSalesAmount"
          placeholder="如 10000.00"
          :maxlength="20"
          addon-before="¥"
        />
      </a-form-item>
      <a-form-item label="最低已结算订单数" name="minSettledOrderCount" extra="留空或填 0 表示不限制">
        <a-input-number v-model:value="form.minSettledOrderCount" :min="0" :precision="0" style="width: 100%" />
      </a-form-item>
      <a-form-item label="最低直推有效分销商数" name="minDirectActiveCount" extra="留空或填 0 表示不限制">
        <a-input-number v-model:value="form.minDirectActiveCount" :min="0" :precision="0" style="width: 100%" />
      </a-form-item>
      <a-alert type="info" show-icon message="全部条件均未配置时不会触发自动晋升。" />
    </a-form>

    <template #footer>
      <div class="drawer-footer">
        <a-button @click="open = false">取消</a-button>
        <a-button type="primary" :loading="props.submitting" @click="handleSubmit">
          {{ isEdit() ? '保存' : '新建' }}
        </a-button>
      </div>
    </template>
  </a-drawer>
</template>

<style scoped>
.drawer-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
</style>
