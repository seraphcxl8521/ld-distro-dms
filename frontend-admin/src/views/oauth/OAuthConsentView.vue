<script setup lang="ts">
import { onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import { usePlatformAuthStore } from '@/stores/platformAuth'
import { agentScopeLabel } from '@/api/agentOAuth'
import { domainOptionLabel, useOAuthConsent } from './useOAuthConsent'
import ThemeToggle from '@/components/ThemeToggle.vue'

const route = useRoute()
const tenantAuth = useTenantAuthStore()
const platformAuth = usePlatformAuthStore()

function redirect(target: string) {
  window.location.assign(target)
}

const {
  params,
  loading,
  submitting,
  context,
  selectedDomains,
  domainOptions,
  canApprove,
  feedback,
  needsTenantLogin,
  loginTarget,
  load,
  decide,
} = useOAuthConsent({
  query: route.query,
  fullPath: route.fullPath,
  tenantAuthenticated: tenantAuth.isAuthenticated,
  platformAuthenticated: platformAuth.isAuthenticated,
  redirect,
})

function domainLabel(value: string, fallback: string): string {
  return domainOptionLabel(value, fallback)
}

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="consent-page">
    <div class="consent-card" v-loading="loading">
      <div class="consent-theme"><ThemeToggle /></div>
      <template v-if="needsTenantLogin">
        <div class="eyebrow">外部智能体授权 · OAuth 2.1</div>
        <h1>请使用租户运营账号登录</h1>
        <p class="subtitle">当前仅检测到平台端登录，外部智能体授权仅面向租户运营账号，不会使用平台 Token。</p>
        <div class="actions">
          <el-button type="primary" @click="redirect(loginTarget)">使用租户运营账号登录</el-button>
        </div>
      </template>

      <template v-else-if="context">
        <div class="eyebrow">外部智能体授权 · OAuth 2.1</div>
        <h1>授权外部智能体访问</h1>
        <p class="subtitle">
          <strong>{{ context.clientName }}</strong> 请求以你的身份只读访问
          <strong>{{ context.workspaceName }}</strong> 的业务数据。
        </p>

        <div class="grant-summary">
          <div class="summary-row">
            <span class="summary-label">请求应用</span>
            <span class="summary-value">
              {{ context.clientName }}
              <span class="muted">（{{ context.clientId }}）</span>
            </span>
          </div>
          <div class="summary-row">
            <span class="summary-label">当前租户</span>
            <span class="summary-value">{{ context.workspaceName }}</span>
          </div>
          <div class="summary-row">
            <span class="summary-label">申请权限</span>
            <span class="summary-value scope-tags">
              <el-tag v-for="scope in context.scopes" :key="scope" size="small" :title="scope">
                {{ agentScopeLabel(scope) }}
              </el-tag>
            </span>
          </div>
        </div>

        <el-alert
          class="readonly-alert"
          type="warning"
          :closable="false"
          show-icon
          title="仅限 dms:l1:read 只读洞察，不可执行任何业务修改，敏感个人信息将强制脱敏"
        />

        <section class="domains-section">
          <div class="domains-head">
            <h2>授权业务域范围</h2>
            <p class="domains-hint">
              该智能体仅能只读查询你勾选的业务域，默认已选中推荐项，可自行取消勾选，至少保留 1 个。
            </p>
          </div>

          <el-checkbox-group
            v-if="domainOptions.length"
            v-model="selectedDomains"
            class="domain-options"
            :disabled="submitting !== ''"
          >
            <el-checkbox
              v-for="option in domainOptions"
              :key="option.value"
              :value="option.value"
              border
            >
              {{ domainLabel(option.value, option.label) }}
              <span class="domain-code">{{ option.value }}</span>
            </el-checkbox>
          </el-checkbox-group>
          <el-alert
            v-else
            type="info"
            :closable="false"
            title="当前账号没有可授权的业务域，无法同意本次授权。"
          />

          <p class="selection-hint" :class="{ warning: selectedDomains.length === 0 }">
            已选择 {{ selectedDomains.length }} / {{ domainOptions.length }} 个业务域
          </p>
        </section>

        <el-alert
          v-if="feedback"
          class="feedback-alert"
          :type="feedback.type"
          :closable="false"
          :title="feedback.message"
          show-icon
        />

        <div class="actions">
          <el-button
            :loading="submitting === 'deny'"
            :disabled="submitting !== ''"
            @click="decide(false)"
          >
            拒绝授权
          </el-button>
          <el-button
            type="primary"
            :loading="submitting === 'approve'"
            :disabled="!canApprove"
            @click="decide(true)"
          >
            同意授权
          </el-button>
        </div>
        <p class="footnote">
          授权后可在「已授权 AI 应用」中随时查看与撤销。若登录已过期，请重新使用租户运营账号登录后返回本页。
        </p>
      </template>

      <template v-else>
        <div class="eyebrow">外部智能体授权 · OAuth 2.1</div>
        <h1>无法完成授权</h1>
        <el-alert
          v-if="feedback"
          type="error"
          :closable="false"
          :title="feedback.message"
          show-icon
        />
        <div class="actions">
          <el-button v-if="params.clientId && params.redirectUri" @click="load">重试</el-button>
          <router-link class="back-link" to="/tenant/workbench">返回工作台</router-link>
        </div>
      </template>
    </div>
  </div>
</template>

<style scoped>
.consent-page {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 100vh;
  padding: 24px 16px;
  background: var(--apple-bg-layout);
}

.consent-theme {
  display: flex;
  justify-content: flex-end;
  margin-bottom: 4px;
}

.consent-card {
  width: 560px;
  max-width: 100%;
  padding: 28px 28px 24px;
  background: var(--apple-bg-container);
  border: 1px solid var(--apple-border);
  border-radius: var(--apple-radius-modal);
  box-shadow: var(--apple-shadow-overlay);
}

.eyebrow {
  margin-bottom: 6px;
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.04em;
  color: var(--apple-text-tertiary);
}

.consent-card h1 {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  color: var(--apple-text);
}

.subtitle {
  margin: 8px 0 18px;
  font-size: 13px;
  line-height: 1.6;
  color: var(--apple-text-secondary);
}

.grant-summary {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 14px 16px;
  border: 1px solid var(--apple-border);
  border-radius: var(--apple-radius-lg);
  background: var(--apple-bg-container);
}

.summary-row {
  display: flex;
  gap: 12px;
  font-size: 13px;
  line-height: 1.5;
}

.summary-label {
  flex: 0 0 72px;
  color: var(--apple-text-secondary);
}

.summary-value {
  color: var(--apple-text);
  word-break: break-all;
}

.muted {
  color: var(--apple-text-tertiary);
}

.scope-tags {
  display: inline-flex;
  flex-wrap: wrap;
  gap: 6px;
}

.readonly-alert {
  margin: 16px 0;
}

.domains-section {
  margin-bottom: 16px;
}

.domains-head h2 {
  margin: 0 0 4px;
  font-size: 14px;
  font-weight: 600;
  color: var(--apple-text);
}

.domains-hint {
  margin: 0 0 10px;
  font-size: 12px;
  line-height: 1.5;
  color: var(--apple-text-secondary);
}

.domain-options {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.domain-code {
  margin-left: 6px;
  font-size: 11px;
  color: var(--apple-text-tertiary);
}

.selection-hint {
  margin: 10px 0 0;
  font-size: 12px;
  color: var(--apple-text-secondary);
}

.selection-hint.warning {
  color: var(--el-color-warning);
}

.feedback-alert {
  margin-bottom: 14px;
}

.actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  margin-top: 16px;
}

.back-link {
  align-self: center;
  font-size: 13px;
  color: var(--el-color-primary);
  text-decoration: none;
}

.back-link:hover,
.back-link:focus-visible {
  color: var(--apple-primary-hover);
  text-decoration: underline;
}

.footnote {
  margin: 14px 0 0;
  font-size: 12px;
  line-height: 1.5;
  color: var(--apple-text-tertiary);
}
</style>
