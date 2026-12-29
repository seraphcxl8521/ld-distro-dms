<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Lock, OfficeBuilding, User } from '@element-plus/icons-vue'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import { ApiError } from '@/api/http'
import { CHANNEL_HOME_PATH, resolveRedirect } from '@/router'

const route = useRoute()
const router = useRouter()
const auth = useTenantAuthStore()

const demoMode = import.meta.env.VITE_DEMO_MODE === 'true'
const form = reactive({
  tenantCode:
    typeof route.query.tenantCode === 'string' ? route.query.tenantCode : demoMode ? 'DEMO_TENANT' : '',
  username: demoMode ? 'demo_admin' : '',
  password: demoMode ? 'demo1234' : '',
})
const submitting = ref(false)

function switchChannel(value: string | number | boolean) {
  if (value === 'platform') {
    void router.push({ path: '/platform/login', query: route.query })
  }
}

async function handleSubmit() {
  if (!form.tenantCode.trim() || !form.username.trim() || !form.password) {
    ElMessage.warning('请输入租户编码、账号和密码')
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
    ElMessage.error(error instanceof ApiError ? error.message : '登录失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <div class="login-card">
      <el-segmented
        block
        :model-value="'tenant'"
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
      <el-form label-position="top" :model="form" @submit.prevent="handleSubmit">
        <el-form-item label="租户编码" prop="tenantCode">
          <el-input v-model="form.tenantCode" size="large" placeholder="请输入租户编码" autocomplete="organization">
            <template #prefix><el-icon><OfficeBuilding /></el-icon></template>
          </el-input>
        </el-form-item>
        <el-form-item label="账号" prop="username">
          <el-input v-model="form.username" size="large" placeholder="请输入账号" autocomplete="username">
            <template #prefix><el-icon><User /></el-icon></template>
          </el-input>
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input
            v-model="form.password"
            type="password"
            show-password
            size="large"
            placeholder="请输入密码"
            autocomplete="current-password"
          >
            <template #prefix><el-icon><Lock /></el-icon></template>
          </el-input>
        </el-form-item>
        <el-button class="login-submit" type="primary" native-type="submit" size="large" :loading="submitting">
          登录
        </el-button>
      </el-form>
      <p v-if="demoMode" class="demo-hint">
        Demo 租户账号：{{ form.tenantCode }} / demo_admin / {{ form.password }}
      </p>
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

.login-submit {
  width: 100%;
}

.demo-hint {
  margin: 14px 0 0;
  font-size: 12px;
  color: var(--apple-text-tertiary);
  text-align: center;
}
</style>
