<script setup lang="ts">
import { computed, onMounted, reactive } from 'vue'
import { Loading, Refresh } from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import { ApiError } from '@/api/http'
import { listDistributors } from '@/api/distributor'
import { listWithdrawals } from '@/api/withdrawal'
import { fetchTenantPayouts } from '@/api/payout'
import { listTenantOrders } from '@/api/order'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import { hasPermission } from '@/utils/permission'

interface TodoCard {
  key: string
  title: string
  description: string
  permission: string
  to: { path: string; query: Record<string, string> }
  /** 轻量分页查询（pageSize: 1），仅取后端返回的真实 total */
  loadTotal: () => Promise<number>
}

interface CardState {
  loading: boolean
  total: number | null
  error: string
}

const CARDS: TodoCard[] = [
  {
    key: 'pending-distributors',
    title: '待审核分销商',
    description: '提交入驻申请、等待审核处理',
    permission: 'distributor:read',
    to: { path: '/tenant/distributors', query: { status: 'PENDING' } },
    loadTotal: async () => (await listDistributors({ pageNo: 1, pageSize: 1, status: 'PENDING' })).total,
  },
  {
    key: 'pending-withdrawals',
    title: '待审批提现申请',
    description: '等待审核的提现申请',
    permission: 'settlement:read',
    to: { path: '/tenant/settlement/withdrawals', query: { status: 'PENDING_REVIEW' } },
    loadTotal: async () => (await listWithdrawals({ pageNo: 1, pageSize: 1, status: 'PENDING_REVIEW' })).total,
  },
  {
    key: 'failed-payouts',
    title: '失败待重试打款执行单',
    description: '打款失败、可在原提现申请上重试',
    permission: 'settlement:read',
    to: { path: '/tenant/settlement/payouts', query: { status: 'PAY_FAILED' } },
    loadTotal: async () => (await fetchTenantPayouts({ pageNo: 1, pageSize: 1, status: 'PAY_FAILED' })).total,
  },
  {
    key: 'pending-settlement-orders',
    title: '待结算 / 挂起分销订单',
    description: '已收货待结算，含结算挂起订单',
    permission: 'order:read',
    to: { path: '/tenant/orders', query: { orderStatus: 'RECEIVED' } },
    loadTotal: async () => (await listTenantOrders({ pageNo: 1, pageSize: 1, orderStatus: 'RECEIVED' })).total,
  },
]

const tenantAuth = useTenantAuthStore()

const visibleCards = computed(() =>
  CARDS.filter((card) => hasPermission(tenantAuth.permissions, card.permission)),
)

const cardStates = reactive<Record<string, CardState>>({})

const loading = computed(() => visibleCards.value.some((card) => cardStates[card.key]?.loading))
const hasError = computed(() => visibleCards.value.some((card) => Boolean(cardStates[card.key]?.error)))

async function loadCounts() {
  const cards = visibleCards.value
  await Promise.all(
    cards.map(async (card) => {
      if (!cardStates[card.key]) {
        cardStates[card.key] = { loading: false, total: null, error: '' }
      }
      // 从 reactive 代理读取，确保后续赋值触发视图更新
      const state = cardStates[card.key]
      state.loading = true
      state.error = ''
      try {
        state.total = await card.loadTotal()
      } catch (error) {
        state.total = null
        state.error = error instanceof ApiError && error.message ? error.message : '加载失败'
      } finally {
        state.loading = false
      }
    }),
  )
}

onMounted(() => {
  void loadCounts()
})
</script>

<template>
  <div class="workbench-page">
    <PageHeader title="运营工作台" subtitle="按当前账号权限汇总待处理事项，数据来自各业务列表接口的真实总数">
      <template #extra>
        <el-button :loading="loading" :icon="Refresh" @click="loadCounts">刷新</el-button>
      </template>
    </PageHeader>

    <div v-if="visibleCards.length > 0" class="todo-grid">
      <router-link v-for="card in visibleCards" :key="card.key" :to="card.to" class="todo-card apple-card">
        <div class="todo-card-head">
          <span class="todo-card-title">{{ card.title }}</span>
          <span class="todo-card-arrow" aria-hidden="true">→</span>
        </div>
        <div class="todo-card-value tabular-nums">
          <el-icon v-if="cardStates[card.key]?.loading" class="is-loading todo-card-spinner"><Loading /></el-icon>
          <template v-else-if="cardStates[card.key]?.error">
            <span class="todo-card-failed" :title="cardStates[card.key].error">—</span>
          </template>
          <template v-else>{{ cardStates[card.key]?.total ?? 0 }}</template>
        </div>
        <div class="todo-card-desc">{{ card.description }}</div>
        <div v-if="cardStates[card.key]?.error" class="todo-card-error">{{ cardStates[card.key].error }}</div>
      </router-link>
    </div>
    <el-empty v-else description="当前账号暂无待办查看权限" />

    <p v-if="hasError" class="workbench-hint">部分待办数量加载失败，可点击右上角刷新重试</p>
  </div>
</template>

<style scoped>
.workbench-page {
  display: flex;
  flex-direction: column;
}

.todo-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
  gap: 16px;
}

.todo-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  color: var(--apple-text);
  text-decoration: none;
  transition: border-color 0.2s ease, box-shadow 0.2s ease;
}

.todo-card:hover,
.todo-card:focus-visible {
  border-color: var(--apple-border-strong);
  box-shadow: 0 4px 12px rgba(0, 0, 0, 0.06);
  color: var(--apple-text);
}

.todo-card:focus-visible {
  outline: 2px solid var(--apple-primary);
  outline-offset: 2px;
}

.todo-card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.todo-card-title {
  font-size: 15px;
  font-weight: 600;
  line-height: 22px;
}

.todo-card-arrow {
  color: var(--apple-text-tertiary);
  font-size: 14px;
}

.todo-card-value {
  min-height: 44px;
  display: flex;
  align-items: center;
  color: var(--apple-text);
  font-size: 36px;
  font-weight: 600;
  line-height: 44px;
  letter-spacing: -0.02em;
}

.todo-card-spinner {
  font-size: 20px;
  color: var(--apple-text-tertiary);
}

.todo-card-failed {
  color: var(--apple-text-tertiary);
}

.todo-card-desc {
  color: var(--apple-text-secondary);
  font-size: 12px;
  line-height: 18px;
}

.todo-card-error {
  color: var(--apple-error-text);
  font-size: 12px;
  line-height: 18px;
}

.workbench-hint {
  margin: 12px 0 0;
  color: var(--apple-text-tertiary);
  font-size: 12px;
}
</style>
