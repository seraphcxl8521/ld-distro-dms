<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { ApiError } from '@/api/http'
import { createPlatformAdmin } from '@/api/platformAdmin'

const props = defineProps<{
  /** 创建成功后通知列表刷新 */
  onSuccess?: () => void
}>()

const open = defineModel<boolean>('open', { required: true })

const formRef = ref<FormInstance>()
const form = reactive({ username: '', password: '', mobile: '' })
const submitting = ref(false)

function resetForm() {
  form.username = ''
  form.password = ''
  form.mobile = ''
  formRef.value?.clearValidate()
}

watch(open, (value) => {
  if (value) resetForm()
})

const rules: FormRules = {
  username: [{ required: true, whitespace: true, message: '请输入用户名', trigger: 'blur' }],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    {
      validator: (_rule, value: string) => {
        if (!value) return Promise.resolve()
        if (value.length < 8 || value.length > 64) {
          return Promise.reject(new Error('密码长度须为 8~64 位'))
        }
        if (!/[A-Za-z]/.test(value) || !/\d/.test(value)) {
          return Promise.reject(new Error('密码必须同时包含字母和数字'))
        }
        return Promise.resolve()
      },
      trigger: 'blur',
    },
  ],
  mobile: [
    {
      pattern: /^$|^1\d{10}$/,
      message: '手机号格式不正确',
      trigger: 'blur',
    },
  ],
}

async function handleSubmit() {
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  submitting.value = true
  try {
    const mobile = form.mobile.trim()
    await createPlatformAdmin({
      username: form.username.trim(),
      password: form.password,
      mobile: mobile || undefined,
    })
    ElMessage.success('平台管理员创建成功')
    open.value = false
    props.onSuccess?.()
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '创建平台管理员失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}

function handleCancel() {
  open.value = false
}
</script>

<template>
  <el-drawer
    v-model="open"
    title="新增平台超管"
    :size="640"
    :close-on-click-modal="false"
    @close="handleCancel"
  >
    <div class="drawer-body">
      <el-alert
        type="info"
        show-icon
        :closable="false"
        title="新建账号默认处于启用状态，请妥善保管初始密码。"
      />
      <el-form
        ref="formRef"
        label-position="top"
        :model="form"
        :rules="rules"
        @submit.prevent="handleSubmit"
      >
        <el-form-item label="用户名" prop="username" required>
          <el-input v-model="form.username" placeholder="请输入用户名" :maxlength="64" />
        </el-form-item>
        <el-form-item label="初始密码" prop="password" required>
          <el-input
            v-model="form.password"
            type="password"
            show-password
            placeholder="请输入初始密码"
            autocomplete="new-password"
          />
          <div class="form-hint">长度 8~64 位，须同时包含字母和数字</div>
        </el-form-item>
        <el-form-item label="手机号" prop="mobile">
          <el-input v-model="form.mobile" placeholder="请输入手机号" :maxlength="11" />
          <div class="form-hint">选填，用于联系与通知</div>
        </el-form-item>
      </el-form>
    </div>
    <template #footer>
      <div class="drawer-footer">
        <el-button @click="handleCancel">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleSubmit">创建</el-button>
      </div>
    </template>
  </el-drawer>
</template>

<style scoped>
.drawer-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.drawer-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.form-hint {
  width: 100%;
  margin-top: 4px;
  color: var(--apple-text-secondary);
  font-size: 12px;
  line-height: 18px;
}
</style>
