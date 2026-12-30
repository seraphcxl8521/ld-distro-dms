<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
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

const rules = ref<CommissionRuleView[]>([])
const loading = ref(false)
const query = reactive<{ status?: RuleStatus; pageNo: number; pageSize: number }>({
  status: undefined,
  pageNo: 1,
  pageSize: 20,
})
const total = ref(0)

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
    ElMessage.error(error instanceof Error ? error.message : '分润规则加载失败')
  } finally {
    loading.value = false
  }
}

function handleCurrentChange(page: number) {
  query.pageNo = page
  void loadRules()
}

function handleSizeChange(size: number) {
  query.pageSize = size
  query.pageNo = 1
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
    ElMessage.success('已启用规则')
    await loadRules()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '启用规则失败')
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
      ElMessage.success('已删除规则')
      if (rules.value.length === 1 && query.pageNo > 1) {
        query.pageNo -= 1
      }
    } else {
      await deactivateCommissionRule(rule.id)
      ElMessage.success('已停用规则')
    }
    dangerOpen.value = false
    await loadRules()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '操作失败')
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
        <el-button v-if="canWrite" type="primary" @click="goCreate">新建规则</el-button>
      </template>
    </PageHeader>

    <el-card :bordered="false" shadow="never" class="rule-card">
      <div class="filter-bar">
        <el-select
          v-model="query.status"
          clearable
          placeholder="生效状态"
          style="width: 160px"
          @change="handleStatusChange"
        >
          <el-option label="生效" value="ACTIVE" />
          <el-option label="停用" value="INACTIVE" />
        </el-select>
        <el-button @click="handleSearch">查询</el-button>
      </div>

      <el-table v-loading="loading" :data="rules" row-key="id">
        <el-table-column label="规则名称" min-width="180">
          <template #default="{ row }">
            <span class="rule-name">{{ row.ruleName }}</span>
          </template>
        </el-table-column>
        <el-table-column label="模式" width="140">
          <template #default="{ row }">
            {{ STRATEGY_LABELS[row.strategyType as CommissionStrategyType] ?? row.strategyType }}
          </template>
        </el-table-column>
        <el-table-column label="生效状态" width="120">
          <template #default="{ row }">
            <StatusBadge
              :tone="row.status === 'ACTIVE' ? 'success' : 'neutral'"
              :label="STATUS_LABELS[row.status as RuleStatus] ?? row.status"
            />
          </template>
        </el-table-column>
        <el-table-column label="默认规则" width="120">
          <template #default="{ row }">
            <StatusBadge v-if="row.isDefault" tone="info" label="默认" />
            <span v-else class="muted">-</span>
          </template>
        </el-table-column>
        <el-table-column label="版本" width="90">
          <template #default="{ row }">{{ row.version }}</template>
        </el-table-column>
        <el-table-column label="更新时间" width="180">
          <template #default="{ row }">
            <span class="tabular-nums">{{ formatDateTime(row.updatedAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" :width="canWrite ? 300 : 120" fixed="right" align="right">
          <template #default="{ row }">
            <div class="row-actions">
              <el-button link type="primary" size="small" @click="goEdit(row)">
                {{ canWrite ? '配置与试算' : '查看与试算' }}
              </el-button>
              <template v-if="canWrite">
                <el-button
                  v-if="row.status === 'INACTIVE'"
                  link
                  type="primary"
                  size="small"
                  @click="handleActivate(row)"
                >
                  启用
                </el-button>
                <el-button v-else link type="danger" size="small" @click="openDeactivate(row)">
                  停用
                </el-button>
                <el-tooltip
                  :content="row.status === 'ACTIVE' ? '生效中的规则不可删除，请先停用' : undefined"
                  :disabled="row.status !== 'ACTIVE'"
                >
                  <span>
                    <el-button
                      link
                      type="danger"
                      size="small"
                      :disabled="row.status === 'ACTIVE'"
                      @click="openDelete(row)"
                    >
                      删除
                    </el-button>
                  </span>
                </el-tooltip>
              </template>
            </div>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无分润规则" />
        </template>
      </el-table>

      <div class="table-pagination">
        <el-pagination
          layout="total, sizes, prev, pager, next"
          :current-page="query.pageNo"
          :page-size="query.pageSize"
          :page-sizes="[10, 20, 50, 100]"
          :total="total"
          @current-change="handleCurrentChange"
          @size-change="handleSizeChange"
        />
      </div>
    </el-card>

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
  color: var(--apple-text);
  font-weight: 500;
}

.muted {
  color: var(--apple-text-tertiary);
}

.row-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 4px;
}

.table-pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}
</style>
