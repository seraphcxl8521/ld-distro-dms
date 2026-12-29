<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { message } from 'ant-design-vue'
import { ApiError } from '@/api/http'
import {
  CHANNEL_TYPE_OPTIONS,
  createChannel,
  updateChannel,
  type ChannelConfigView,
  type ChannelSecretCreatedView,
  type ChannelType,
} from '@/api/systemConfig'

const CHANNEL_CODE_PATTERN = /^[A-Za-z0-9_-]{2,64}$/

interface Props {
  /** 编辑的渠道；null 表示新建 */
  channel?: ChannelConfigView | null
}

const props = withDefaults(defineProps<Props>(), {
  channel: null,
})

const emit = defineEmits<{
  created: [result: ChannelSecretCreatedView]
  updated: [channel: ChannelConfigView]
}>()

const open = defineModel<boolean>('open', { required: true })

const isEdit = computed(() => props.channel !== null)
const isMallWebhook = computed(() => (isEdit.value ? props.channel?.channelType === 'MALL_WEBHOOK' : form.channelType === 'MALL_WEBHOOK'))

const form = reactive({
  channelType: 'MALL_WEBHOOK' as ChannelType,
  channelCode: '',
  appKey: '',
  secret: '',
  extraConfigJson: '',
})

const errors = reactive({
  channelType: '',
  channelCode: '',
  appKey: '',
  secret: '',
  extraConfigJson: '',
})

const submitting = ref(false)

function clearErrors() {
  errors.channelType = ''
  errors.channelCode = ''
  errors.appKey = ''
  errors.secret = ''
  errors.extraConfigJson = ''
}

function resetForm() {
  clearErrors()
  const current = props.channel
  form.channelType = current?.channelType ?? 'MALL_WEBHOOK'
  form.channelCode = current?.channelCode ?? ''
  form.appKey = current?.appKey ?? ''
  // 编辑时不回填密钥（后端永不回显），留空表示不修改
  form.secret = ''
  form.extraConfigJson = current?.extraConfigJson ?? ''
}

watch(open, (value) => {
  if (value) resetForm()
})

function validateForm(): boolean {
  clearErrors()
  let valid = true
  if (!isEdit.value) {
    if (!form.channelType) {
      errors.channelType = '请选择渠道类型'
      valid = false
    }
    if (!CHANNEL_CODE_PATTERN.test(form.channelCode.trim())) {
      errors.channelCode = '渠道编码须为 2~64 位字母、数字、下划线或连字符'
      valid = false
    }
    if (!isMallWebhook.value) {
      if (!form.appKey.trim()) {
        errors.appKey = '请填写 AppKey'
        valid = false
      }
      if (!form.secret.trim()) {
        errors.secret = '请填写密钥'
        valid = false
      }
    }
  }
  if (!isMallWebhook.value && form.appKey.trim().length > 1024) {
    errors.appKey = 'AppKey 长度不能超过 1024'
    valid = false
  }
  if (!isMallWebhook.value && form.secret.length > 2048) {
    errors.secret = '密钥长度不能超过 2048'
    valid = false
  }
  const extra = form.extraConfigJson.trim()
  if (extra) {
    try {
      JSON.parse(extra)
    } catch {
      errors.extraConfigJson = '扩展配置须为合法的 JSON'
      valid = false
    }
  }
  return valid
}

async function handleSubmit() {
  if (submitting.value || !validateForm()) return
  submitting.value = true
  const extra = form.extraConfigJson.trim()
  try {
    if (isEdit.value && props.channel) {
      const channelId = props.channel.id
      const updated = isMallWebhook.value
        ? await updateChannel(channelId, { extraConfigJson: extra })
        : await updateChannel(channelId, {
            appKey: form.appKey.trim() || undefined,
            secret: form.secret || undefined,
            extraConfigJson: extra,
          })
      open.value = false
      message.success('外部渠道已更新')
      emit('updated', updated)
    } else {
      const created = isMallWebhook.value
        ? await createChannel({
            channelType: form.channelType,
            channelCode: form.channelCode.trim(),
            extraConfigJson: extra || undefined,
          })
        : await createChannel({
            channelType: form.channelType,
            channelCode: form.channelCode.trim(),
            appKey: form.appKey.trim(),
            secret: form.secret,
            extraConfigJson: extra || undefined,
          })
      form.secret = ''
      open.value = false
      message.success('外部渠道已创建')
      emit('created', created)
    }
  } catch (error) {
    message.error(error instanceof ApiError ? error.message : '保存外部渠道失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}

function handleCancel() {
  form.secret = ''
  open.value = false
}
</script>

<template>
  <a-drawer
    v-model:open="open"
    :title="isEdit ? '编辑外部渠道' : '新建外部渠道'"
    :width="520"
    :mask-closable="false"
    destroy-on-close
  >
    <a-form layout="vertical" :model="form" @submit.prevent="handleSubmit">
      <a-form-item
        label="渠道类型"
        :required="!isEdit"
        :validate-status="errors.channelType ? 'error' : undefined"
        :help="errors.channelType || undefined"
      >
        <a-select
          v-model:value="form.channelType"
          :options="CHANNEL_TYPE_OPTIONS"
          :disabled="isEdit"
          placeholder="请选择渠道类型"
        />
      </a-form-item>

      <a-form-item
        label="渠道编码"
        :required="!isEdit"
        :validate-status="errors.channelCode ? 'error' : undefined"
        :help="errors.channelCode || '2~64 位字母、数字、下划线或连字符，创建后不可修改'"
      >
        <a-input v-model:value="form.channelCode" :disabled="isEdit" placeholder="例如 MALL_MAIN" :maxlength="64" />
      </a-form-item>

      <template v-if="isMallWebhook">
        <a-alert
          v-if="!isEdit"
          type="info"
          show-icon
          class="form-tip"
          message="商城回调渠道的 AppKey 与密钥由系统创建时自动生成，密钥仅在创建成功后展示一次。"
        />
        <a-alert
          v-else
          type="info"
          show-icon
          class="form-tip"
          message="商城回调渠道不支持直接修改 AppKey 或密钥，如需更换请使用「轮换密钥」。"
        />
      </template>

      <template v-else>
        <a-form-item
          label="AppKey"
          :required="!isEdit"
          :validate-status="errors.appKey ? 'error' : undefined"
          :help="errors.appKey || (isEdit ? '留空表示不修改' : undefined)"
        >
          <a-input
            v-model:value="form.appKey"
            :placeholder="isEdit ? '留空表示不修改' : '请输入渠道 AppKey'"
            autocomplete="off"
            :maxlength="1024"
          />
        </a-form-item>

        <a-form-item
          label="密钥"
          :required="!isEdit"
          :validate-status="errors.secret ? 'error' : undefined"
          :help="errors.secret || (isEdit ? '留空表示不修改；已配置的密钥不会回显' : '打款渠道密钥仅加密保存，创建后不会回显')"
        >
          <a-input-password
            v-model:value="form.secret"
            :placeholder="isEdit ? '留空表示不修改' : '请输入渠道密钥'"
            autocomplete="new-password"
            :maxlength="2048"
          />
        </a-form-item>
      </template>

      <a-form-item
        label="扩展配置（JSON）"
        :validate-status="errors.extraConfigJson ? 'error' : undefined"
        :help="errors.extraConfigJson || '可选，须为合法 JSON，例如回调地址或商户号等渠道参数'"
      >
        <a-textarea
          v-model:value="form.extraConfigJson"
          :rows="5"
          placeholder='例如 {"notifyUrl":"https://example.com/callback"}'
          spellcheck="false"
        />
      </a-form-item>
    </a-form>

    <template #footer>
      <div class="drawer-footer">
        <a-button :disabled="submitting" @click="handleCancel">取消</a-button>
        <a-button type="primary" :loading="submitting" @click="handleSubmit">
          {{ isEdit ? '保存修改' : '创建渠道' }}
        </a-button>
      </div>
    </template>
  </a-drawer>
</template>

<style scoped>
.form-tip {
  margin-bottom: 16px;
}

.drawer-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
</style>
