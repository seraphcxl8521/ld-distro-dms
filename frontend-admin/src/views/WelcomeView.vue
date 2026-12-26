<script setup lang="ts">
import { ref } from 'vue'
import { fetchTenants, type TenantSummary } from '@/api/platform'
import { fetchDashboardOverview, type DashboardOverview } from '@/api/tenant'

const loading = ref(false)
const errorMessage = ref('')
const tenants = ref<TenantSummary[]>([])
const overview = ref<DashboardOverview | null>(null)

async function probeApis() {
  loading.value = true
  errorMessage.value = ''
  try {
    const [tenantList, tenantOverview] = await Promise.all([
      fetchTenants(),
      fetchDashboardOverview(),
    ])
    tenants.value = tenantList
    overview.value = tenantOverview
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '接口暂不可用'
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <a-result
    status="success"
    title="ld-distro-dms 管理后台骨架已就绪"
    sub-title="已封装 /api/platform 与 /api/tenant 请求客户端，可直接进入业务开发。"
  >
    <template #extra>
      <a-button type="primary" :loading="loading" @click="probeApis">探测后端接口</a-button>
    </template>
  </a-result>

  <a-alert
    v-if="errorMessage"
    type="warning"
    show-icon
    :message="errorMessage"
    description="后端服务未启动时显示此提示属于正常现象，不影响前端构建。"
    style="margin-top: 16px"
  />

  <a-descriptions v-if="overview" title="租户运营总览" bordered :column="2" style="margin-top: 24px">
    <a-descriptions-item label="分销商数量">{{ overview.distributorCount }}</a-descriptions-item>
    <a-descriptions-item label="订单数量">{{ overview.orderCount }}</a-descriptions-item>
    <a-descriptions-item label="待审核提现">{{ overview.pendingWithdrawalCount }}</a-descriptions-item>
  </a-descriptions>

  <a-table
    v-if="tenants.length"
    row-key="id"
    :pagination="false"
    :data-source="tenants"
    style="margin-top: 24px"
  >
    <a-table-column title="租户编码" data-index="tenantCode" />
    <a-table-column title="租户名称" data-index="tenantName" />
    <a-table-column title="状态" data-index="status" />
  </a-table>
</template>
