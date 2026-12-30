<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import MoneyText from '@/components/MoneyText.vue'
import DangerConfirmModal from '@/components/DangerConfirmModal.vue'
import TierFormDrawer from './components/TierFormDrawer.vue'
import { createTier, deleteTier, listTiers, updateTier, type TierSaveParams, type TierView } from '@/api/tier'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import { hasPermission } from '@/utils/permission'

function formatDateTime(value: string | null | undefined): string {
  return value ? value.replace('T', ' ').slice(0, 19) : '-'
}

const authStore = useTenantAuthStore()
const canWrite = computed(() => hasPermission(authStore.permissions, 'distributor:tier:write'))

const loading = ref(false)
const tiers = ref<TierView[]>([])

const drawerOpen = ref(false)
const submitting = ref(false)
const editingTier = ref<TierView | null>(null)

const deleteOpen = ref(false)
const deleting = ref(false)
const deleteTarget = ref<TierView | null>(null)

const deleteSummary = computed(() => {
  const tier = deleteTarget.value
  if (!tier) return []
  return [
    { label: '等级编码', value: tier.tierCode },
    { label: '等级名称', value: tier.tierName },
    { label: '等级数值', value: tier.tierLevel },
  ]
})

function hasRuleThreshold(rule: TierView['upgradeRule']): boolean {
  return Boolean(
    (rule?.minSettledSalesAmount && rule.minSettledSalesAmount > 0) ||
      (rule?.minSettledOrderCount && rule.minSettledOrderCount > 0) ||
      (rule?.minDirectActiveCount && rule.minDirectActiveCount > 0),
  )
}

function isAnyMode(rule: TierView['upgradeRule']): boolean {
  return rule?.matchMode === 'ANY'
}

async function loadTiers() {
  loading.value = true
  try {
    tiers.value = await listTiers()
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editingTier.value = null
  drawerOpen.value = true
}

function openEdit(tier: TierView) {
  editingTier.value = tier
  drawerOpen.value = true
}

async function handleSubmit(payload: TierSaveParams) {
  submitting.value = true
  try {
    if (editingTier.value) {
      await updateTier(editingTier.value.id, payload)
      ElMessage.success('分销商等级已更新')
    } else {
      await createTier(payload)
      ElMessage.success('分销商等级已新建')
    }
    drawerOpen.value = false
    await loadTiers()
  } finally {
    submitting.value = false
  }
}

function openDelete(tier: TierView) {
  deleteTarget.value = tier
  deleteOpen.value = true
}

async function handleDelete() {
  if (!deleteTarget.value) return
  deleting.value = true
  try {
    await deleteTier(deleteTarget.value.id)
    ElMessage.success('分销商等级已删除')
    deleteOpen.value = false
    deleteTarget.value = null
    await loadTiers()
  } finally {
    deleting.value = false
  }
}

onMounted(loadTiers)
</script>

<template>
  <div class="tier-list-view">
    <PageHeader title="分销商等级" subtitle="维护分销商等级与自动晋升条件，等级编码与等级数值在租户内唯一">
      <template v-if="canWrite" #extra>
        <el-button type="primary" @click="openCreate">新建分销商等级</el-button>
      </template>
    </PageHeader>

    <div class="apple-card">
      <el-table
        v-loading="loading"
        class="apple-table"
        row-key="id"
        :data="tiers"
      >
        <el-table-column prop="tierLevel" label="等级数值" width="100" />
        <el-table-column prop="tierCode" label="等级编码" width="120" />
        <el-table-column prop="tierName" label="等级名称" width="160" />
        <el-table-column label="晋升条件">
          <template #default="{ row }">
            <span v-if="!hasRuleThreshold(row.upgradeRule)" class="rule-empty">不限制</span>
            <div v-else class="rule-summary tabular-nums">
              <span class="rule-mode">{{ isAnyMode(row.upgradeRule) ? '任一满足' : '全部满足' }}：</span>
              <span v-if="row.upgradeRule.minSettledSalesAmount && row.upgradeRule.minSettledSalesAmount > 0">
                已结算销售金额 ≥ <MoneyText :cents="row.upgradeRule.minSettledSalesAmount" :colorize="false" />
              </span>
              <span v-if="row.upgradeRule.minSettledOrderCount && row.upgradeRule.minSettledOrderCount > 0">
                已结算订单数 ≥ {{ row.upgradeRule.minSettledOrderCount }}
              </span>
              <span v-if="row.upgradeRule.minDirectActiveCount && row.upgradeRule.minDirectActiveCount > 0">
                直推有效分销商数 ≥ {{ row.upgradeRule.minDirectActiveCount }}
              </span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="更新时间" width="180">
          <template #default="{ row }">
            {{ formatDateTime(row.updatedAt) }}
          </template>
        </el-table-column>
        <el-table-column label="操作" width="140" align="right">
          <template #default="{ row }">
            <el-space v-if="canWrite">
              <el-button link type="primary" size="small" @click="openEdit(row as TierView)">编辑</el-button>
              <el-button link type="danger" size="small" @click="openDelete(row as TierView)">删除</el-button>
            </el-space>
            <span v-else class="readonly-tip">仅查看</span>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <TierFormDrawer
      v-model:open="drawerOpen"
      :tier="editingTier"
      :submitting="submitting"
      @submit="handleSubmit"
    />

    <DangerConfirmModal
      v-model:open="deleteOpen"
      title="删除分销商等级"
      :summary="deleteSummary"
      warning="删除后该分销商等级不再可用；若等级下仍存在分销商，后端将拒绝删除。"
      :require-reason="true"
      :confirm-loading="deleting"
      confirm-text="确认删除"
      @confirm="handleDelete"
    />
  </div>
</template>

<style scoped>
.rule-summary {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 12px;
  color: var(--apple-text);
  font-size: 13px;
  line-height: 20px;
}

.rule-mode {
  color: var(--apple-text-secondary);
}

.rule-empty,
.readonly-tip {
  color: var(--apple-text-secondary);
  font-size: 13px;
}
</style>
