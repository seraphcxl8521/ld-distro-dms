<script lang="ts">
/** 受影响对象摘要项 */
export interface DangerSummaryItem {
  label: string
  value: string | number
  tone?: 'default' | 'warning' | 'danger'
}

/** 二次确认通过后回传的数据 */
export interface DangerConfirmPayload {
  reason: string
  confirmKeyword?: string
  acknowledged: boolean
}
</script>

<script setup lang="ts">
import { ref, watch } from 'vue'

interface Props {
  /** 操作标题 */
  title: string
  /** 受影响对象摘要键值列表 */
  summary?: DangerSummaryItem[]
  /** 警示文案 */
  warning?: string
  /** 操作原因是否必填 */
  requireReason?: boolean
  /** 操作原因输入框占位提示 */
  reasonPlaceholder?: string
  /** 操作原因输入框标签 */
  reasonLabel?: string
  /** 需输入的确认词（不可逆操作） */
  confirmKeyword?: string
  /** 是否要求勾选确认（不可逆操作） */
  requireAcknowledge?: boolean
  /** 勾选确认文案 */
  acknowledgeText?: string
  /** 确认按钮文案 */
  confirmText?: string
  /** 取消按钮文案 */
  cancelText?: string
  /** 外部提交加载态 */
  confirmLoading?: boolean
}

const props = withDefaults(defineProps<Props>(), {
  summary: () => [],
  warning: '',
  requireReason: true,
  reasonPlaceholder: '请输入操作原因',
  reasonLabel: '操作原因',
  confirmKeyword: '',
  requireAcknowledge: false,
  acknowledgeText: '我已确认该操作不可撤销，并了解由此产生的影响',
  confirmText: '确认操作',
  cancelText: '取消',
  confirmLoading: false,
})

const emit = defineEmits<{
  confirm: [payload: DangerConfirmPayload]
  cancel: []
}>()

const open = defineModel<boolean>('open', { required: true })

const reason = ref('')
const keywordInput = ref('')
const acknowledged = ref(false)

const reasonError = ref('')
const keywordError = ref('')
const acknowledgeError = ref('')

function resetForm() {
  reason.value = ''
  keywordInput.value = ''
  acknowledged.value = false
  reasonError.value = ''
  keywordError.value = ''
  acknowledgeError.value = ''
}

function handleConfirm() {
  reasonError.value = ''
  keywordError.value = ''
  acknowledgeError.value = ''

  let valid = true
  if (props.requireReason && !reason.value.trim()) {
    reasonError.value = '请填写操作原因'
    valid = false
  }
  if (props.confirmKeyword && keywordInput.value.trim() !== props.confirmKeyword) {
    keywordError.value = `请输入确认词「${props.confirmKeyword}」`
    valid = false
  }
  if (props.requireAcknowledge && !acknowledged.value) {
    acknowledgeError.value = '请勾选确认项后再继续'
    valid = false
  }
  if (!valid) return

  emit('confirm', {
    reason: reason.value.trim(),
    confirmKeyword: props.confirmKeyword ? keywordInput.value.trim() : undefined,
    acknowledged: acknowledged.value,
  })
}

function handleCancel() {
  resetForm()
  open.value = false
  emit('cancel')
}

watch(open, () => resetForm())
watch(reason, () => {
  if (reasonError.value) reasonError.value = ''
})
watch(keywordInput, () => {
  if (keywordError.value) keywordError.value = ''
})
watch(acknowledged, () => {
  if (acknowledgeError.value) acknowledgeError.value = ''
})
</script>

<template>
  <a-modal
    v-model:open="open"
    :title="props.title"
    :width="540"
    :mask-closable="false"
    :confirm-loading="props.confirmLoading"
    :ok-text="props.confirmText"
    :cancel-text="props.cancelText"
    :ok-button-props="{ danger: true }"
    @ok="handleConfirm"
    @cancel="handleCancel"
  >
    <div class="danger-confirm">
      <div v-if="props.warning" class="danger-warning">
        {{ props.warning }}
      </div>

      <div v-if="props.summary.length > 0" class="danger-summary">
        <div class="danger-summary-title">受影响对象</div>
        <dl class="danger-summary-list">
          <div v-for="(item, index) in props.summary" :key="`${item.label}-${index}`" class="danger-summary-row">
            <dt>{{ item.label }}</dt>
            <dd :class="{ 'is-warning': item.tone === 'warning', 'is-danger': item.tone === 'danger' }">
              {{ item.value }}
            </dd>
          </div>
        </dl>
      </div>

      <a-form layout="vertical" @submit.prevent="handleConfirm">
        <a-form-item
          :label="props.reasonLabel"
          :required="props.requireReason"
          :validate-status="reasonError ? 'error' : undefined"
          :help="reasonError || undefined"
        >
          <a-textarea
            v-model:value="reason"
            :placeholder="props.reasonPlaceholder"
            :rows="3"
            :maxlength="500"
            show-count
          />
        </a-form-item>

        <a-form-item
          v-if="props.confirmKeyword"
          :label="`请输入确认词「${props.confirmKeyword}」`"
          required
          :validate-status="keywordError ? 'error' : undefined"
          :help="keywordError || undefined"
        >
          <a-input v-model:value="keywordInput" :placeholder="`请输入 ${props.confirmKeyword}`" />
        </a-form-item>

        <a-form-item v-if="props.requireAcknowledge" :validate-status="acknowledgeError ? 'error' : undefined">
          <a-checkbox v-model:checked="acknowledged">{{ props.acknowledgeText }}</a-checkbox>
          <div v-if="acknowledgeError" class="danger-field-error">{{ acknowledgeError }}</div>
        </a-form-item>
      </a-form>
    </div>
  </a-modal>
</template>

<style scoped>
.danger-confirm {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.danger-warning {
  padding: 10px 12px;
  border: 1px solid rgba(255, 59, 48, 0.28);
  border-radius: 8px;
  color: #c4241b;
  background: rgba(255, 59, 48, 0.08);
  font-size: 13px;
  line-height: 20px;
}

.danger-summary {
  padding: 12px 14px;
  border: 1px solid #e5e5ea;
  border-radius: 8px;
  background: #f5f5f7;
}

.danger-summary-title {
  margin-bottom: 8px;
  color: #6e6e73;
  font-size: 12px;
  font-weight: 500;
}

.danger-summary-list {
  margin: 0;
}

.danger-summary-row {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  padding: 4px 0;
  font-size: 13px;
  line-height: 20px;
}

.danger-summary-row dt {
  flex-shrink: 0;
  color: #6e6e73;
}

.danger-summary-row dd {
  margin: 0;
  color: #1d1d1f;
  font-weight: 500;
  text-align: right;
  word-break: break-all;
}

.danger-summary-row dd.is-warning {
  color: #b25000;
}

.danger-summary-row dd.is-danger {
  color: #ff3b30;
}

.danger-field-error {
  margin-top: 4px;
  color: #ff3b30;
  font-size: 12px;
  line-height: 18px;
}
</style>
