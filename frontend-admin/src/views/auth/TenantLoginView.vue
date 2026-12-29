<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import { BankOutlined, LockOutlined, UserOutlined } from '@ant-design/icons-vue'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import { ApiError } from '@/api/http'
import { CHANNEL_HOME_PATH, resolveRedirect } from '@/router'

const route = useRoute()
const router = useRouter()
const auth = useTenantAuthStore()

const form = reactive({
  tenantCode: typeof route.query.tenantCode === 'string' ? route.query.tenantCode : '',
  username: '',
  password: '',
})
const submitting = ref(false)

function switchChannel(value: string | number) {
  if (value === 'platform') {
    void router.push({ path: '/platform/login', query: route.query })
  }
}

async function handleSubmit() {
  if (!form.tenantCode.trim() || !form.username.trim() || !form.password) {
    message.warning('请输入租户编码、账号和密码')
    return
  }
  submitting.value = true
  try {
    const result = await auth.login({
      tenantCode: form.tenantCode.trim(),
      username: form.username.trim(),
      password: form.password,
    })
    try {
      localStorage.setItem('dms_tenant_code', result.tenantCode)
    } catch {
      // 存储不可用时仅影响顶栏租户标识展示
    }
    const target = resolveRedirect(route.query.redirect)
    await router.replace(target && target.startsWith('/tenant') ? target : CHANNEL_HOME_PATH.tenant)
  } catch (error) {
    message.error(error instanceof ApiError ? error.message : '登录失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <div class="login-card">
      <a-segmented
        block
        :value="'tenant'"
        :options="[
          { label: '平台端', value: 'platform' },
          { label: '租户端', value: 'tenant' },
        ]"
        @change="switchChannel"
      />
      <div class="login-heading">
        <h1>租户运营后台</h1>
        <p>使用租户编码与运营账号登录</p>
      </div>
      <a-form layout="vertical" :model="form" @submit.prevent="handleSubmit">
        <a-form-item label="租户编码" name="tenantCode" :rules="[{ required: true, message: '请输入租户编码' }]">
          <a-input v-model:value="form.tenantCode" size="large" placeholder="请输入租户编码" autocomplete="organization">
            <template #prefix><BankOutlined /></template>
          </a-input>
        </a-form-item>
        <a-form-item label="账号" name="username" :rules="[{ required: true, message: '请输入账号' }]">
          <a-input v-model:value="form.username" size="large" placeholder="请输入账号" autocomplete="username">
            <template #prefix><UserOutlined /></template>
          </a-input>
        </a-form-item>
        <a-form-item label="密码" name="password" :rules="[{ required: true, message: '请输入密码' }]">
          <a-input-password
            v-model:value="form.password"
            size="large"
            placeholder="请输入密码"
            autocomplete="current-password"
          >
            <template #prefix><LockOutlined /></template>
          </a-input-password>
        </a-form-item>
        <a-button type="primary" html-type="submit" size="large" block :loading="submitting">登录</a-button>
      </a-form>
    </div>
  </div>
</template>

<style scoped>
.login-page {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 100vh;
  background: var(--apple-bg-layout);
}

.login-card {
  width: 380px;
  padding: 28px 28px 24px;
  background: var(--apple-bg-container);
  border: 1px solid var(--apple-border);
  border-radius: var(--apple-radius-modal);
  box-shadow: var(--apple-shadow-overlay);
}

.login-heading {
  margin: 24px 0 20px;
  text-align: center;
}

.login-heading h1 {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  color: var(--apple-text);
}

.login-heading p {
  margin: 6px 0 0;
  font-size: 13px;
  color: var(--apple-text-secondary);
}
</style>
