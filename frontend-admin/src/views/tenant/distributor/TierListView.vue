<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { message } from 'ant-design-vue'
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

const columns = [
  { title: '等级数值', dataIndex: 'tierLevel', key: 'tierLevel', width: 100 },
  { title: '等级编码', dataIndex: 'tierCode', key: 'tierCode', width: 120 },
  { title: '等级名称', dataIndex: 'tierName', key: 'tierName', width: 160 },
  { title: '晋升条件', key: 'upgradeRule' },
  { title: '更新时间', dataIndex: 'updatedAt', key: 'updatedAt', width: 180 },
  { title: '操作', key: 'actions', width: 140 },
]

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
      message.success('分销商等级已更新')
    } else {
      await createTier(payload)
      message.success('分销商等级已新建')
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
    message.success('分销商等级已删除')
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
        <a-button type="primary" @click="openCreate">新建分销商等级</a-button>
      </template>
    </PageHeader>

    <a-card :bordered="false">
      <a-table
        :columns="columns"
        :data-source="tiers"
        :loading="loading"
        :pagination="false"
        row-key="id"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'upgradeRule'">
            <span v-if="!hasRuleThreshold(record.upgradeRule)" class="rule-empty">不限制</span>
            <div v-else class="rule-summary tabular-nums">
              <span class="rule-mode">{{ isAnyMode(record.upgradeRule) ? '任一满足' : '全部满足' }}：</span>
              <span v-if="record.upgradeRule.minSettledSalesAmount && record.upgradeRule.minSettledSalesAmount > 0">
                已结算销售金额 ≥ <MoneyText :cents="record.upgradeRule.minSettledSalesAmount" :colorize="false" />
              </span>
              <span v-if="record.upgradeRule.minSettledOrderCount && record.upgradeRule.minSettledOrderCount > 0">
                已结算订单数 ≥ {{ record.upgradeRule.minSettledOrderCount }}
              </span>
              <span v-if="record.upgradeRule.minDirectActiveCount && record.upgradeRule.minDirectActiveCount > 0">
                直推有效分销商数 ≥ {{ record.upgradeRule.minDirectActiveCount }}
              </span>
            </div>
          </template>
          <template v-else-if="column.key === 'updatedAt'">
            {{ formatDateTime(record.updatedAt) }}
          </template>
          <template v-else-if="column.key === 'actions'">
            <a-space v-if="canWrite">
              <a-button type="link" size="small" @click="openEdit(record as TierView)">编辑</a-button>
              <a-button type="link" size="small" danger @click="openDelete(record as TierView)">删除</a-button>
            </a-space>
            <span v-else class="readonly-tip">仅查看</span>
          </template>
        </template>
      </a-table>
    </a-card>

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
  color: #1d1d1f;
  font-size: 13px;
  line-height: 20px;
}

.rule-mode {
  color: #6e6e73;
}

.rule-empty,
.readonly-tip {
  color: #6e6e73;
  font-size: 13px;
}
</style>
