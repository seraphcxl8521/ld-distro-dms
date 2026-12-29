<script setup lang="ts">
import { reactive, ref } from 'vue'
import { message } from 'ant-design-vue'
import { ApiError } from '@/api/http'
import { usePlatformAuthStore } from '@/stores/platformAuth'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import type { AuthChannel } from '@/api/http'

const props = defineProps<{ channel: AuthChannel }>()
const open = defineModel<boolean>('open', { required: true })

const platformAuth = usePlatformAuthStore()
const tenantAuth = useTenantAuthStore()

const form = reactive({ oldPassword: '', newPassword: '', confirmPassword: '' })
const submitting = ref(false)

function resetForm() {
  form.oldPassword = ''
  form.newPassword = ''
  form.confirmPassword = ''
}

function validateNewPassword(value: string): boolean {
  if (value.length < 8 || value.length > 64) {
    message.warning('新密码长度须为 8~64 位')
    return false
  }
  if (!/[A-Za-z]/.test(value) || !/\d/.test(value)) {
    message.warning('新密码必须同时包含字母和数字')
    return false
  }
  return true
}

async function handleOk() {
  if (!form.oldPassword || !form.newPassword) {
    message.warning('请填写原密码和新密码')
    return
  }
  if (!validateNewPassword(form.newPassword)) return
  if (form.newPassword !== form.confirmPassword) {
    message.warning('两次输入的新密码不一致')
    return
  }
  if (form.newPassword === form.oldPassword) {
    message.warning('新密码不能与原密码相同')
    return
  }
  submitting.value = true
  try {
    const params = { oldPassword: form.oldPassword, newPassword: form.newPassword }
    if (props.channel === 'platform') {
      await platformAuth.changePassword(params)
    } else {
      await tenantAuth.changePassword(params)
    }
    message.success('密码修改成功，请使用新密码重新登录')
    resetForm()
    open.value = false
    // 后端改密后已踢出全部会话，Store 同步清理本地状态；此处主动跳回对应通道登录页
    const { default: router } = await import('@/router')
    await router.replace(props.channel === 'platform' ? '/platform/login' : '/tenant/login')
  } catch (error) {
    message.error(error instanceof ApiError ? error.message : '密码修改失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}

function handleCancel() {
  resetForm()
  open.value = false
}
</script>

<template>
  <a-modal
    v-model:open="open"
    title="修改密码"
    :confirm-loading="submitting"
    ok-text="确认修改"
    cancel-text="取消"
    :mask-closable="false"
    @ok="handleOk"
    @cancel="handleCancel"
  >
    <a-form layout="vertical" :model="form" @submit.prevent="handleOk">
      <a-form-item label="原密码" required>
        <a-input-password v-model:value="form.oldPassword" placeholder="请输入原密码" autocomplete="current-password" />
      </a-form-item>
      <a-form-item label="新密码" required extra="长度 8~64 位，须同时包含字母和数字">
        <a-input-password v-model:value="form.newPassword" placeholder="请输入新密码" autocomplete="new-password" />
      </a-form-item>
      <a-form-item label="确认新密码" required>
        <a-input-password v-model:value="form.confirmPassword" placeholder="请再次输入新密码" autocomplete="new-password" />
      </a-form-item>
    </a-form>
  </a-modal>
</template>
