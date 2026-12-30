<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Plus, Refresh } from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import PiiPlaintextButton from '@/components/PiiPlaintextButton.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { ApiError } from '@/api/http'
import {
  DISTRIBUTOR_STATUS_META,
  approveDistributor,
  listDistributors,
  listDistributorTiers,
  listDistributorTree,
  revealDistributorPlainMobile,
  type DistributorActionType,
  type DistributorPageQuery,
  type DistributorStatus,
  type DistributorSummaryView,
  type DistributorTreeQuery,
  type TierView,
} from '@/api/distributor'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import { buildDistributorTree, type DistributorTreeNode } from '@/utils/distributorTree'
import { hasPermission } from '@/utils/permission'
import DistributorActionModals from './components/DistributorActionModals.vue'
import DistributorCreateDrawer from './components/DistributorCreateDrawer.vue'
import DistributorDetailDrawer from './components/DistributorDetailDrawer.vue'
import type { EntityId } from '@/api/types'

const route = useRoute()
const tenantAuth = useTenantAuthStore()

const canCreate = computed(() => hasPermission(tenantAuth.permissions, 'distributor:status:write'))
const canAudit = computed(() => hasPermission(tenantAuth.permissions, 'distributor:audit'))
const canFreeze = computed(() => hasPermission(tenantAuth.permissions, 'distributor:status:write'))
const canAdjustTier = computed(() => hasPermission(tenantAuth.permissions, 'distributor:tier:write'))
const canReparent = computed(() => hasPermission(tenantAuth.permissions, 'distributor:reparent'))
const canTerminate = computed(() => hasPermission(tenantAuth.permissions, 'distributor:status:write'))

const statusOptions = (Object.keys(DISTRIBUTOR_STATUS_META) as DistributorStatus[]).map((value) => ({
  label: DISTRIBUTOR_STATUS_META[value].label,
  value,
}))

const filters = reactive<{
  status: DistributorStatus | undefined
  tierId: number | undefined
  keyword: string
  distributorNo: string
  inviteCode: string
  mobile: string
}>({
  status: undefined,
  tierId: undefined,
  keyword: '',
  distributorNo: '',
  inviteCode: '',
  mobile: '',
})

const pagination = reactive({ pageNo: 1, pageSize: 20, total: 0 })
const rows = ref<DistributorSummaryView[]>([])
const tiers = ref<TierView[]>([])
const loading = ref(false)
const detailOpen = ref(false)
const detailId = ref<EntityId | null>(null)

type DistributorTreeRow = DistributorTreeNode<DistributorSummaryView>
const viewMode = ref<'list' | 'tree'>('list')
const treeRows = ref<DistributorTreeRow[]>([])
const treeNodeCount = ref(0)
const treeExpandAll = ref(true)
const tableKey = ref(0)

const createOpen = ref(false)
const activeAction = ref<DistributorActionType | null>(null)
const activeRow = ref<DistributorSummaryView | null>(null)

const tierOptions = computed(() =>
  tiers.value.map((tier) => ({ label: tier.tierName, value: tier.id })),
)

const tierNameById = computed(() => {
  const map = new Map<EntityId, string>()
  for (const tier of tiers.value) map.set(tier.id, tier.tierName)
  return map
})

function hasActiveFilters(): boolean {
  return Boolean(
    filters.status ||
      filters.tierId !== undefined ||
      filters.keyword.trim() ||
      filters.distributorNo.trim() ||
      filters.inviteCode.trim() ||
      filters.mobile.trim(),
  )
}

function buildQuery(): DistributorPageQuery {
  const query: DistributorPageQuery = { pageNo: pagination.pageNo, pageSize: pagination.pageSize }
  if (filters.status) query.status = filters.status
  if (filters.tierId !== undefined) query.tierId = filters.tierId
  const keyword = filters.keyword.trim()
  const distributorNo = filters.distributorNo.trim()
  const inviteCode = filters.inviteCode.trim()
  const mobile = filters.mobile.trim()
  if (keyword) query.keyword = keyword
  if (distributorNo) query.distributorNo = distributorNo
  if (inviteCode) query.inviteCode = inviteCode
  if (mobile) query.mobile = mobile
  return query
}

async function loadDistributors() {
  loading.value = true
  try {
    const page = await listDistributors(buildQuery())
    rows.value = page.items
    pagination.total = page.total
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '加载分销商列表失败，请稍后重试')
  } finally {
    loading.value = false
  }
}

async function loadTiers() {
  try {
    tiers.value = await listDistributorTiers()
  } catch {
    // 等级下拉仅用于筛选与调级，加载失败不阻塞列表
    tiers.value = []
  }
}

function buildTreeQuery(): DistributorTreeQuery {
  const query = buildQuery()
  delete (query as Partial<DistributorPageQuery>).pageNo
  delete (query as Partial<DistributorPageQuery>).pageSize
  return query
}

async function loadTree() {
  loading.value = true
  try {
    const list = await listDistributorTree(buildTreeQuery())
    treeRows.value = buildDistributorTree(list)
    treeNodeCount.value = list.length
    tableKey.value += 1
  } catch (error) {
    treeRows.value = []
    treeNodeCount.value = 0
    ElMessage.error(error instanceof ApiError ? error.message : '加载分销商树失败，请稍后重试')
  } finally {
    loading.value = false
  }
}

function refreshCurrent() {
  if (viewMode.value === 'tree') {
    void loadTree()
  } else {
    void loadDistributors()
  }
}

function handleViewModeChange() {
  if (viewMode.value === 'tree') {
    treeExpandAll.value = true
    void loadTree()
  } else {
    void loadDistributors()
  }
}

function setTreeExpandAll(expand: boolean) {
  treeExpandAll.value = expand
  tableKey.value += 1
}

function handleSearch() {
  pagination.pageNo = 1
  refreshCurrent()
}

function handleReset() {
  filters.status = undefined
  filters.tierId = undefined
  filters.keyword = ''
  filters.distributorNo = ''
  filters.inviteCode = ''
  filters.mobile = ''
  pagination.pageNo = 1
  refreshCurrent()
}

function handlePageChange(page: number) {
  pagination.pageNo = page
  void loadDistributors()
}

function handlePageSizeChange(pageSize: number) {
  pagination.pageSize = pageSize
  pagination.pageNo = 1
  void loadDistributors()
}

function openAction(type: DistributorActionType, row: DistributorSummaryView) {
  activeRow.value = row
  activeAction.value = type
}

function openDetailById(id: EntityId) {
  detailId.value = id
  detailOpen.value = true
}

function handleViewDetail(row: DistributorSummaryView) {
  openDetailById(row.id)
}

function handleActionSuccess(action: DistributorActionType) {
  if ((action === 'approve' || action === 'reject') && filters.status === 'PENDING') {
    // 审核后条目可能不再匹配当前状态筛选，回到第一页重新加载
    pagination.pageNo = 1
  }
  refreshCurrent()
}

function handleCreated() {
  pagination.pageNo = 1
  refreshCurrent()
}

function statusMeta(status: DistributorStatus) {
  return DISTRIBUTOR_STATUS_META[status]
}

function revealMobile(row: DistributorSummaryView): Promise<string> {
  return revealDistributorPlainMobile(row.id).then((result) => result.mobile)
}

const approvingId = ref<EntityId | null>(null)

async function handleApprove(record: DistributorSummaryView) {
  if (approvingId.value !== null) return
  approvingId.value = record.id
  try {
    await approveDistributor(record.id)
    ElMessage.success('审核通过')
    handleActionSuccess('approve')
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '审核通过失败，请稍后重试')
  } finally {
    approvingId.value = null
  }
}

function handleRowAction(type: DistributorActionType, record: DistributorSummaryView) {
  openAction(type, record)
}

onMounted(() => {
  // 工作台卡片可携带 ?status=PENDING 直达待审核筛选态
  const status = typeof route.query.status === 'string' ? route.query.status : ''
  if (status && Object.prototype.hasOwnProperty.call(DISTRIBUTOR_STATUS_META, status)) {
    filters.status = status as DistributorStatus
  }
  void loadTiers()
  void loadDistributors()
})
</script>

<template>
  <div class="distributor-list-page">
    <PageHeader title="分销商列表" subtitle="管理分销商建档、审核、状态治理、调级与移线清退">
      <template #extra>
        <el-radio-group v-model="viewMode" size="small" @change="handleViewModeChange">
          <el-radio-button value="list">列表</el-radio-button>
          <el-radio-button value="tree">树状</el-radio-button>
        </el-radio-group>
        <el-button :loading="loading" @click="refreshCurrent">
          <el-icon><Refresh /></el-icon>
          刷新
        </el-button>
        <el-button v-if="canCreate" type="primary" @click="createOpen = true">
          <el-icon><Plus /></el-icon>
          新建分销商
        </el-button>
      </template>
    </PageHeader>

    <div class="apple-card filter-card">
      <div class="filter-fields">
        <div class="filter-item">
          <span class="filter-label">状态</span>
          <el-select
            v-model="filters.status"
            clearable
            placeholder="全部状态"
            class="filter-select"
          >
            <el-option
              v-for="item in statusOptions"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </div>
        <div class="filter-item">
          <span class="filter-label">分销商等级</span>
          <el-select
            v-model="filters.tierId"
            clearable
            placeholder="全部等级"
            class="filter-select"
          >
            <el-option
              v-for="item in tierOptions"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </div>
        <div class="filter-item">
          <span class="filter-label">昵称关键词</span>
          <el-input v-model="filters.keyword" clearable placeholder="模糊匹配昵称" class="filter-input" />
        </div>
        <div class="filter-item">
          <span class="filter-label">分销商编号</span>
          <el-input v-model="filters.distributorNo" clearable placeholder="精确匹配" class="filter-input" />
        </div>
        <div class="filter-item">
          <span class="filter-label">邀请码</span>
          <el-input v-model="filters.inviteCode" clearable placeholder="精确匹配" class="filter-input" />
        </div>
        <div class="filter-item">
          <span class="filter-label">手机号</span>
          <el-input v-model="filters.mobile" clearable placeholder="完整 11 位手机号" class="filter-input" />
        </div>
      </div>
      <div class="filter-actions">
        <el-button type="primary" :loading="loading" @click="handleSearch">查询</el-button>
        <el-button @click="handleReset">重置</el-button>
      </div>
    </div>

    <div class="apple-card table-card">
      <div v-if="viewMode === 'tree'" class="tree-toolbar">
        <span class="tree-summary">
          共 {{ treeNodeCount }} 个节点{{ hasActiveFilters() ? '（含匹配路径上级）' : '' }}
        </span>
        <div class="tree-actions">
          <el-button size="small" :disabled="treeExpandAll" @click="setTreeExpandAll(true)">
            展开全部
          </el-button>
          <el-button size="small" :disabled="!treeExpandAll" @click="setTreeExpandAll(false)">
            收起全部
          </el-button>
        </div>
      </div>
      <el-table
        :key="`${viewMode}-${tableKey}`"
        v-loading="loading"
        class="apple-table"
        row-key="id"
        :data="viewMode === 'tree' ? treeRows : rows"
        :tree-props="{ children: 'children' }"
        :default-expand-all="viewMode === 'tree' && treeExpandAll"
      >
        <el-table-column prop="distributorNo" label="分销商编号" width="150">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.distributorNo }}</span>
          </template>
        </el-table-column>
        <el-table-column label="手机号" width="190">
          <template #default="{ row }">
            <PiiPlaintextButton
              :masked-value="row.mobileMasked"
              :fetcher="() => revealMobile(row)"
            />
          </template>
        </el-table-column>
        <el-table-column prop="nickname" label="昵称" width="120">
          <template #default="{ row }">{{ row.nickname || '-' }}</template>
        </el-table-column>
        <el-table-column prop="inviteCode" label="邀请码" width="120">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.inviteCode }}</span>
          </template>
        </el-table-column>
        <el-table-column label="分销商等级" width="130">
          <template #default="{ row }">
            {{
              tierNameById.get(row.tierId)
                ? `${tierNameById.get(row.tierId)}（Lv.${row.tierLevel}）`
                : `Lv.${row.tierLevel}`
            }}
          </template>
        </el-table-column>
        <el-table-column label="上级分销商 ID" width="120">
          <template #default="{ row }">
            <el-button
              v-if="Number(row.parentId) !== 0"
              link
              type="primary"
              size="small"
              class="id-link"
              @click="openDetailById(row.parentId)"
            >
              {{ row.parentId }}
            </el-button>
            <span v-else>根节点</span>
          </template>
        </el-table-column>
        <el-table-column prop="depth" label="层级深度" width="100">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.depth }}</span>
          </template>
        </el-table-column>
        <el-table-column v-if="viewMode === 'tree'" label="下级节点" width="90">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.children?.length ?? 0 }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="directActiveCount" label="直推有效数" width="110">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.directActiveCount }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <StatusBadge :tone="statusMeta(row.status).tone" :label="statusMeta(row.status).label" />
          </template>
        </el-table-column>
        <el-table-column label="创建时间" width="170">
          <template #default="{ row }">
            <span class="tabular-nums">{{ String(row.createdAt ?? '').replace('T', ' ') }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" fixed="right" width="420" align="right">
          <template #default="{ row }">
            <div class="row-actions">
              <el-button link type="primary" size="small" @click="handleViewDetail(row)">
                查看详情
              </el-button>

              <template v-if="canAudit && row.status === 'PENDING'">
                <el-popconfirm
                  title="确认审核通过该分销商？"
                  confirm-button-text="审核通过"
                  cancel-button-text="取消"
                  @confirm="handleApprove(row)"
                >
                  <template #reference>
                    <el-button link type="primary" size="small" :loading="approvingId === row.id">审核通过</el-button>
                  </template>
                </el-popconfirm>
                <el-button link type="danger" size="small" @click="handleRowAction('reject', row)">驳回</el-button>
              </template>

              <template v-if="canFreeze && row.status === 'ACTIVE'">
                <el-button link type="danger" size="small" @click="handleRowAction('freeze', row)">冻结</el-button>
              </template>
              <template v-if="canFreeze && row.status === 'FROZEN'">
                <el-button link type="primary" size="small" @click="handleRowAction('unfreeze', row)">解冻</el-button>
              </template>

              <template v-if="canAdjustTier && (row.status === 'ACTIVE' || row.status === 'FROZEN')">
                <el-button link type="primary" size="small" @click="handleRowAction('adjustTier', row)">调级</el-button>
              </template>

              <template v-if="canFreeze && row.status !== 'TERMINATED'">
                <el-button link type="primary" size="small" @click="handleRowAction('resetPassword', row)">
                  重置密码
                </el-button>
              </template>

              <template v-if="canReparent && (row.status === 'ACTIVE' || row.status === 'FROZEN')">
                <el-button link type="primary" size="small" @click="handleRowAction('reparent', row)">移线</el-button>
              </template>

              <template v-if="canTerminate && (row.status === 'ACTIVE' || row.status === 'FROZEN')">
                <el-button link type="danger" size="small" @click="handleRowAction('terminate', row)">清退</el-button>
              </template>
            </div>
          </template>
        </el-table-column>

        <template #empty>
          <span>{{ hasActiveFilters() ? '当前筛选条件下无匹配记录' : '暂无数据' }}</span>
        </template>
      </el-table>

      <div v-if="viewMode === 'list'" class="table-pagination">
        <el-pagination
          v-model:current-page="pagination.pageNo"
          v-model:page-size="pagination.pageSize"
          :total="pagination.total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next, jumper"
          @current-change="handlePageChange"
          @size-change="handlePageSizeChange"
        />
      </div>
    </div>

    <DistributorCreateDrawer v-model:open="createOpen" :tiers="tiers" @created="handleCreated" />

    <DistributorActionModals v-model:action="activeAction" :distributor="activeRow" :tiers="tiers" @success="handleActionSuccess" />

    <DistributorDetailDrawer :open="detailOpen" :distributor-id="detailId" @close="detailOpen = false" />
  </div>
</template>

<style scoped>
.distributor-list-page {
  display: flex;
  flex-direction: column;
}

.filter-card {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  justify-content: space-between;
  gap: 12px 16px;
  margin-bottom: 16px;
}

.filter-fields {
  display: flex;
  flex: 1;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 12px;
  min-width: 0;
}

.filter-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.filter-label {
  color: var(--apple-text-secondary);
  font-size: 12px;
  font-weight: 500;
  line-height: 18px;
}

.filter-select,
.filter-input {
  width: 160px;
}

.filter-actions {
  display: flex;
  gap: 8px;
}

.table-card {
  padding: 8px 16px 16px;
}

.tree-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 8px;
}

.tree-summary {
  color: var(--apple-text-secondary);
  font-size: 12px;
}

.tree-actions {
  display: flex;
  gap: 8px;
}

.row-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: 0;
}

.row-actions :deep(.el-button.is-link) {
  padding: 0 4px;
  height: 24px;
}

.id-link {
  padding: 0;
  font-variant-numeric: tabular-nums;
}

.table-pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}
</style>
