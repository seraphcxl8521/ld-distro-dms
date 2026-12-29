<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import DangerConfirmModal, { type DangerSummaryItem } from '@/components/DangerConfirmModal.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import {
  activateCommissionRule,
  deactivateCommissionRule,
  deleteCommissionRule,
  listCommissionRules,
  type CommissionRuleView,
  type CommissionStrategyType,
  type RuleStatus,
} from '@/api/commissionRuleList'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import { hasPermission } from '@/utils/permission'

const router = useRouter()
const tenantAuth = useTenantAuthStore()

const canWrite = computed(() => hasPermission(tenantAuth.permissions, 'commission:rule:write'))

const STRATEGY_LABELS: Record<CommissionStrategyType, string> = {
  MULTI_LEVEL_RATE: '多级比例',
  TIER_DIFF: '等级极差',
  HYBRID: '混合',
}

const STATUS_LABELS: Record<RuleStatus, string> = {
  ACTIVE: '生效',
  INACTIVE: '停用',
}

const columns = [
  { title: '规则名称', key: 'ruleName', dataIndex: 'ruleName' },
  { title: '模式', key: 'strategyType', dataIndex: 'strategyType', width: 140 },
  { title: '生效状态', key: 'status', dataIndex: 'status', width: 120 },
  { title: '默认规则', key: 'isDefault', dataIndex: 'isDefault', width: 120 },
  { title: '版本', key: 'version', dataIndex: 'version', width: 90 },
  { title: '更新时间', key: 'updatedAt', dataIndex: 'updatedAt', width: 180 },
  { title: '操作', key: 'actions', width: canWrite.value ? 300 : 120, fixed: 'right' as const },
]

const rules = ref<CommissionRuleView[]>([])
const loading = ref(false)
const query = reactive<{ status?: RuleStatus; pageNo: number; pageSize: number }>({
  status: undefined,
  pageNo: 1,
  pageSize: 20,
})
const total = ref(0)

const pagination = computed(() => ({
  current: query.pageNo,
  pageSize: query.pageSize,
  total: total.value,
  showSizeChanger: true,
  pageSizeOptions: ['10', '20', '50', '100'],
  showTotal: (count: number) => `共 ${count} 条`,
}))

async function loadRules() {
  loading.value = true
  try {
    const page = await listCommissionRules({
      status: query.status,
      pageNo: query.pageNo,
      pageSize: query.pageSize,
    })
    rules.value = page.items
    total.value = page.total
  } catch (error) {
    message.error(error instanceof Error ? error.message : '分润规则加载失败')
  } finally {
    loading.value = false
  }
}

function handleTableChange(pager: { current?: number; pageSize?: number }) {
  query.pageNo = pager.current ?? 1
  query.pageSize = pager.pageSize ?? query.pageSize
  void loadRules()
}

function handleStatusChange() {
  query.pageNo = 1
  void loadRules()
}

function handleSearch() {
  query.pageNo = 1
  void loadRules()
}

function formatDateTime(value?: string): string {
  if (!value) return '-'
  return value.replace('T', ' ').slice(0, 19)
}

function goCreate() {
  void router.push({ name: 'tenant-commission-rule-create' })
}

function goEdit(rule: CommissionRuleView) {
  void router.push({ name: 'tenant-commission-rule-edit', params: { ruleId: rule.id } })
}

const dangerOpen = ref(false)
const dangerLoading = ref(false)
const dangerAction = ref<'deactivate' | 'delete' | null>(null)
const dangerRule = ref<CommissionRuleView | null>(null)

const dangerTitle = computed(() =>
  dangerAction.value === 'delete' ? '删除分润规则' : '停用分润规则',
)

const dangerWarning = computed(() =>
  dangerAction.value === 'delete'
    ? '删除后不可恢复，该规则及其 SKU/类目覆盖配置将一并删除。'
    : '停用后该规则不再参与分润计算；若它是默认规则，将同时取消默认标记。',
)

const dangerSummary = computed<DangerSummaryItem[]>(() => {
  const rule = dangerRule.value
  if (!rule) return []
  return [
    { label: '规则名称', value: rule.ruleName },
    { label: '模式', value: STRATEGY_LABELS[rule.strategyType] ?? rule.strategyType },
    { label: '当前状态', value: STATUS_LABELS[rule.status] ?? rule.status, tone: 'warning' },
    { label: '当前版本', value: `v${rule.version}` },
  ]
})

const dangerConfirmText = computed(() => (dangerAction.value === 'delete' ? '确认删除' : '确认停用'))

async function handleActivate(rule: CommissionRuleView) {
  try {
    await activateCommissionRule(rule.id)
    message.success('已启用规则')
    await loadRules()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '启用规则失败')
  }
}

function openDeactivate(rule: CommissionRuleView) {
  dangerAction.value = 'deactivate'
  dangerRule.value = rule
  dangerOpen.value = true
}

function openDelete(rule: CommissionRuleView) {
  dangerAction.value = 'delete'
  dangerRule.value = rule
  dangerOpen.value = true
}

async function handleDangerConfirm() {
  const rule = dangerRule.value
  const action = dangerAction.value
  if (!rule || !action) return
  dangerLoading.value = true
  try {
    if (action === 'delete') {
      await deleteCommissionRule(rule.id)
      message.success('已删除规则')
      if (rules.value.length === 1 && query.pageNo > 1) {
        query.pageNo -= 1
      }
    } else {
      await deactivateCommissionRule(rule.id)
      message.success('已停用规则')
    }
    dangerOpen.value = false
    await loadRules()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '操作失败')
  } finally {
    dangerLoading.value = false
  }
}

onMounted(() => {
  void loadRules()
})
</script>

<template>
  <div class="commission-rule-list">
    <PageHeader title="分润规则" subtitle="管理多级比例、等级极差与混合分润规则，进入独立配置页维护覆盖与试算">
      <template #extra>
        <a-button v-if="canWrite" type="primary" @click="goCreate">新建规则</a-button>
      </template>
    </PageHeader>

    <a-card :bordered="false" class="rule-card">
      <div class="filter-bar">
        <a-select
          v-model:value="query.status"
          allow-clear
          placeholder="生效状态"
          style="width: 160px"
          :options="[
            { label: '生效', value: 'ACTIVE' },
            { label: '停用', value: 'INACTIVE' },
          ]"
          @change="handleStatusChange"
        />
        <a-button @click="handleSearch">查询</a-button>
      </div>

      <a-table
        row-key="id"
        :columns="columns"
        :data-source="rules"
        :loading="loading"
        :pagination="pagination"
        :scroll="{ x: 1080 }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'ruleName'">
            <span class="rule-name">{{ record.ruleName }}</span>
          </template>
          <template v-else-if="column.key === 'strategyType'">
            {{ STRATEGY_LABELS[record.strategyType as CommissionStrategyType] ?? record.strategyType }}
          </template>
          <template v-else-if="column.key === 'status'">
            <StatusBadge
              :tone="record.status === 'ACTIVE' ? 'success' : 'neutral'"
              :label="STATUS_LABELS[record.status as RuleStatus] ?? record.status"
            />
          </template>
          <template v-else-if="column.key === 'isDefault'">
            <StatusBadge v-if="record.isDefault" tone="info" label="默认" />
            <span v-else class="muted">-</span>
          </template>
          <template v-else-if="column.key === 'updatedAt'">
            <span class="tabular-nums">{{ formatDateTime(record.updatedAt) }}</span>
          </template>
          <template v-else-if="column.key === 'actions'">
            <a-space :size="4">
              <a-button type="link" size="small" @click="goEdit(record)">
                {{ canWrite ? '配置与试算' : '查看与试算' }}
              </a-button>
              <template v-if="canWrite">
                <a-button
                  v-if="record.status === 'INACTIVE'"
                  type="link"
                  size="small"
                  @click="handleActivate(record)"
                >
                  启用
                </a-button>
                <a-button v-else type="link" size="small" danger @click="openDeactivate(record)">
                  停用
                </a-button>
                <a-tooltip
                  :title="record.status === 'ACTIVE' ? '生效中的规则不可删除，请先停用' : undefined"
                >
                  <a-button
                    type="link"
                    size="small"
                    danger
                    :disabled="record.status === 'ACTIVE'"
                    @click="openDelete(record)"
                  >
                    删除
                  </a-button>
                </a-tooltip>
              </template>
            </a-space>
          </template>
        </template>
        <template #emptyText>
          <a-empty description="暂无分润规则" />
        </template>
      </a-table>
    </a-card>

    <DangerConfirmModal
      v-model:open="dangerOpen"
      :title="dangerTitle"
      :warning="dangerWarning"
      :summary="dangerSummary"
      :require-reason="false"
      :require-acknowledge="dangerAction === 'delete'"
      :confirm-text="dangerConfirmText"
      :confirm-loading="dangerLoading"
      @confirm="handleDangerConfirm"
    />
  </div>
</template>

<style scoped>
.rule-card {
  border-radius: 12px;
}

.filter-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 16px;
}

.rule-name {
  color: #1d1d1f;
  font-weight: 500;
}

.muted {
  color: #86868b;
}
</style>
