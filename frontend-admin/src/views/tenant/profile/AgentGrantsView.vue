<script setup lang="ts">
import { computed, onMounted } from 'vue'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import {
  formatGrantTime,
  grantDomainsLabel,
  grantOwnerLabel,
  grantStatusLabel,
  isTenantGrantAdmin,
  useAgentGrants,
} from './useAgentGrants'

const tenantAuth = useTenantAuthStore()
const isTenantAdmin = computed(() => isTenantGrantAdmin(tenantAuth.permissions))
const subtitle = computed(() =>
  isTenantAdmin.value
    ? '查看并管理本租户内全部外部智能体授权记录；撤销后对应令牌立即失效'
    : '管理当前账号授权的外部 AI 应用；撤销后对应令牌立即失效',
)

const { grants, loading, loadError, revokingId, load, revoke } = useAgentGrants()

onMounted(() => {
  void load()
})
</script>

<template>
  <div class="agent-grants-page document-page">
    <PageHeader title="已授权 AI 应用" :subtitle="subtitle">
      <template #extra>
        <el-button :loading="loading" @click="load">刷新</el-button>
      </template>
    </PageHeader>

    <el-alert
      v-if="loadError"
      class="section"
      type="error"
      :closable="false"
      show-icon
      :title="loadError"
    />

    <div class="apple-card table-card">
      <el-table
        v-loading="loading"
        class="apple-table"
        row-key="id"
        :data="grants"
        style="width: 100%"
      >
        <el-table-column v-if="isTenantAdmin" label="所属账号" width="90">
          <template #default="{ row }">{{ grantOwnerLabel(row) }}</template>
        </el-table-column>
        <el-table-column prop="clientName" label="应用名称" min-width="100" show-overflow-tooltip />
        <el-table-column prop="clientId" label="客户端 ID" min-width="130" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.clientId || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="已授权业务域" min-width="125">
          <template #default="{ row }">{{ grantDomainsLabel(row) }}</template>
        </el-table-column>
        <el-table-column prop="createdAt" label="授权时间" width="155">
          <template #default="{ row }">
            <span class="tabular-nums">{{ formatGrantTime(row.createdAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="lastUsedAt" label="最近调用时间" width="155">
          <template #default="{ row }">
            <span class="tabular-nums">
              {{ row.lastUsedAt ? formatGrantTime(row.lastUsedAt) : '尚未调用' }}
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="expiresAt" label="过期时间" width="155">
          <template #default="{ row }">
            <span class="tabular-nums">{{ formatGrantTime(row.expiresAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="90">
          <template #default="{ row }">
            <StatusBadge
              :tone="row.status === 'ACTIVE' ? 'success' : 'neutral'"
              :label="grantStatusLabel(row.status)"
            />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="100" fixed="right" align="right">
          <template #default="{ row }">
            <el-button
              v-if="row.status === 'ACTIVE'"
              link
              type="danger"
              size="small"
              :loading="revokingId === row.id"
              @click="revoke(row)"
            >
              撤销授权
            </el-button>
            <span v-else class="empty-text">-</span>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无已授权 AI 应用" />
        </template>
      </el-table>
    </div>
  </div>
</template>

<style scoped>
.agent-grants-page {
  min-width: 0;
}

.section {
  margin-bottom: 12px;
}

.table-card {
  padding: 8px 12px 12px;
}

.empty-text {
  color: var(--apple-text-tertiary);
  font-size: 12px;
}
</style>
