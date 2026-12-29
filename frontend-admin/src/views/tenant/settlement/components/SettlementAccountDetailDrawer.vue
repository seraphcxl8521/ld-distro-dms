<script setup lang="ts">
import { ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import MoneyText from '@/components/MoneyText.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { getSettlementAccount, type SettlementAccountView } from '@/api/settlementAccount'
import type { EntityId } from '@/api/types'

interface Props {
  /** 分销商 ID（账户维度唯一键） */
  distributorId: EntityId | null
  /** 外部写操作完成后递增，触发重新拉取详情 */
  refreshKey?: number
}

const props = withDefaults(defineProps<Props>(), { refreshKey: 0 })
const open = defineModel<boolean>('open', { required: true })

const account = ref<SettlementAccountView | null>(null)
const loading = ref(false)

function formatDateTime(value: string | null | undefined): string {
  if (!value) return '-'
  return value.replace('T', ' ').slice(0, 19)
}

async function load() {
  if (props.distributorId === null) return
  loading.value = true
  try {
    account.value = await getSettlementAccount(props.distributorId)
  } catch (error) {
    ElMessage.error(error instanceof Error && error.message ? error.message : '加载结算账户详情失败')
  } finally {
    loading.value = false
  }
}

watch(
  () => [open.value, props.distributorId, props.refreshKey] as const,
  ([isOpen]) => {
    if (isOpen) {
      account.value = null
      void load()
    }
  },
  { immediate: true },
)
</script>

<template>
  <el-drawer v-model="open" title="结算账户详情" direction="rtl" :size="640">
    <div v-loading="loading" class="drawer-body">
      <div v-if="account" class="account-detail">
        <section class="detail-meta apple-card">
          <div class="meta-item">
            <span class="meta-label">分销商 ID</span>
            <span class="meta-value tabular-nums">{{ account.distributorId }}</span>
          </div>
          <div class="meta-item">
            <span class="meta-label">账户 ID</span>
            <span class="meta-value tabular-nums">{{ account.accountId }}</span>
          </div>
          <div class="meta-item">
            <span class="meta-label">账户状态</span>
            <StatusBadge
              :tone="account.status === 'FROZEN' ? 'warning' : 'success'"
              :label="account.status === 'FROZEN' ? '已止付' : '正常'"
            />
          </div>
          <div class="meta-item">
            <span class="meta-label">更新时间</span>
            <span class="meta-value tabular-nums">{{ formatDateTime(account.updatedAt) }}</span>
          </div>
        </section>

        <section class="bucket-grid">
          <div class="bucket-card apple-card">
            <span class="bucket-label">冻结余额</span>
            <MoneyText class="bucket-amount" :cents="account.frozenAmount" :colorize="false" />
          </div>
          <div class="bucket-card apple-card">
            <span class="bucket-label">可提现余额</span>
            <MoneyText class="bucket-amount" :cents="account.withdrawableAmount" :colorize="false" />
          </div>
          <div class="bucket-card apple-card">
            <span class="bucket-label">提现中金额</span>
            <MoneyText class="bucket-amount" :cents="account.pendingWithdrawAmount" :colorize="false" />
          </div>
          <div class="bucket-card apple-card">
            <span class="bucket-label">待抵扣欠款</span>
            <MoneyText
              class="bucket-amount"
              :class="{ 'is-arrears': account.arrearsAmount > 0 }"
              :cents="account.arrearsAmount"
              :colorize="false"
            />
          </div>
        </section>

        <p class="detail-hint">
          冻结余额为待售后期结算的分润；提现中金额为在途打款冻结金额，不可人工核销；待抵扣欠款由逆向冲正产生，后续分润结算时优先抵扣。
        </p>
      </div>
      <el-empty v-else-if="!loading" description="暂无账户信息" />
    </div>
  </el-drawer>
</template>

<style scoped>
.account-detail {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.detail-meta {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px 20px;
}

.meta-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.meta-label {
  color: var(--apple-text-secondary);
  font-size: 12px;
  font-weight: 500;
  line-height: 18px;
}

.meta-value {
  color: var(--apple-text);
  font-size: 14px;
  font-weight: 500;
  line-height: 20px;
  word-break: break-all;
}

.bucket-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.bucket-card {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 14px 16px;
}

.bucket-label {
  color: var(--apple-text-secondary);
  font-size: 12px;
  font-weight: 500;
  line-height: 18px;
}

.bucket-amount {
  color: var(--apple-text);
  font-size: 18px;
  font-weight: 600;
  line-height: 24px;
}

.bucket-amount.is-arrears {
  color: var(--apple-error);
}

.detail-hint {
  margin: 0;
  color: var(--apple-text-secondary);
  font-size: 12px;
  line-height: 20px;
}

.drawer-body {
  min-height: 160px;
}
</style>
