<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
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
    ElMessage.warning('新密码长度须为 8~64 位')
    return false
  }
  if (!/[A-Za-z]/.test(value) || !/\d/.test(value)) {
    ElMessage.warning('新密码必须同时包含字母和数字')
    return false
  }
  return true
}

async function handleOk() {
  if (!form.oldPassword || !form.newPassword) {
    ElMessage.warning('请填写原密码和新密码')
    return
  }
  if (!validateNewPassword(form.newPassword)) return
  if (form.newPassword !== form.confirmPassword) {
    ElMessage.warning('两次输入的新密码不一致')
    return
  }
  if (form.newPassword === form.oldPassword) {
    ElMessage.warning('新密码不能与原密码相同')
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
    ElMessage.success('密码修改成功，请使用新密码重新登录')
    resetForm()
    open.value = false
    // 后端改密后已踢出全部会话，Store 同步清理本地状态；此处主动跳回对应通道登录页
    const { default: router } = await import('@/router')
    await router.replace(props.channel === 'platform' ? '/platform/login' : '/tenant/login')
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '密码修改失败，请稍后重试')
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
  <el-dialog
    v-model="open"
    title="修改密码"
    width="480px"
    :close-on-click-modal="false"
    @close="resetForm"
  >
    <el-form label-position="top" :model="form" @submit.prevent="handleOk">
      <el-form-item label="原密码" required>
        <el-input
          v-model="form.oldPassword"
          type="password"
          show-password
          placeholder="请输入原密码"
          autocomplete="current-password"
        />
      </el-form-item>
      <el-form-item label="新密码" required>
        <el-input
          v-model="form.newPassword"
          type="password"
          show-password
          placeholder="请输入新密码"
          autocomplete="new-password"
        />
        <div class="form-extra">长度 8~64 位，须同时包含字母和数字</div>
      </el-form-item>
      <el-form-item label="确认新密码" required>
        <el-input
          v-model="form.confirmPassword"
          type="password"
          show-password
          placeholder="请再次输入新密码"
          autocomplete="new-password"
        />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="handleCancel">取消</el-button>
      <el-button type="primary" :loading="submitting" @click="handleOk">确认修改</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.form-extra {
  width: 100%;
  margin-top: 4px;
  color: var(--apple-text-tertiary);
  font-size: 12px;
  line-height: 18px;
}
</style>
