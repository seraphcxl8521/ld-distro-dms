<script setup lang="ts">
import { computed, h, onMounted, reactive, ref } from 'vue'
import { message } from 'ant-design-vue'
import type { TableColumnsType, TablePaginationConfig } from 'ant-design-vue'
import { PlusOutlined, ReloadOutlined } from '@ant-design/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import PiiPlaintextButton from '@/components/PiiPlaintextButton.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { ApiError } from '@/api/http'
import {
  DISTRIBUTOR_STATUS_META,
  approveDistributor,
  getDistributor,
  listDistributors,
  listDistributorTiers,
  revealDistributorPlainMobile,
  type DistributorActionType,
  type DistributorDetailView,
  type DistributorPageQuery,
  type DistributorStatus,
  type DistributorSummaryView,
  type TierView,
} from '@/api/distributor'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import { hasPermission } from '@/utils/permission'
import DistributorActionModals from './components/DistributorActionModals.vue'
import DistributorCreateDrawer from './components/DistributorCreateDrawer.vue'

/** 列表行「查看详情」事件载荷：供 T2.5 详情抽屉挂接 */
export interface DistributorDetailEventPayload {
  distributorId: number
  row: DistributorSummaryView
  detail: DistributorDetailView
}

const emit = defineEmits<{
  viewDetail: [payload: DistributorDetailEventPayload]
}>()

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
const detailLoadingId = ref<number | null>(null)

const createOpen = ref(false)
const activeAction = ref<DistributorActionType | null>(null)
const activeRow = ref<DistributorSummaryView | null>(null)

const tierOptions = computed(() =>
  tiers.value.map((tier) => ({ label: tier.tierName, value: tier.id })),
)

const tierNameById = computed(() => {
  const map = new Map<number, string>()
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
    message.error(error instanceof ApiError ? error.message : '加载分销商列表失败，请稍后重试')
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

function handleSearch() {
  pagination.pageNo = 1
  void loadDistributors()
}

function handleReset() {
  filters.status = undefined
  filters.tierId = undefined
  filters.keyword = ''
  filters.distributorNo = ''
  filters.inviteCode = ''
  filters.mobile = ''
  pagination.pageNo = 1
  void loadDistributors()
}

function handleTableChange(page: TablePaginationConfig) {
  pagination.pageNo = page.current ?? 1
  pagination.pageSize = page.pageSize ?? 20
  void loadDistributors()
}

function openAction(type: DistributorActionType, row: DistributorSummaryView) {
  activeRow.value = row
  activeAction.value = type
}

async function handleViewDetail(row: DistributorSummaryView) {
  if (detailLoadingId.value !== null) return
  detailLoadingId.value = row.id
  try {
    const detail = await getDistributor(row.id)
    // 预留事件钩子：T2.5 详情抽屉通过 @view-detail 挂接，未挂接时给出基础提示
    emit('viewDetail', { distributorId: row.id, row, detail })
  } catch (error) {
    message.error(error instanceof ApiError ? error.message : '加载分销商详情失败，请稍后重试')
  } finally {
    detailLoadingId.value = null
  }
}

function handleActionSuccess(action: DistributorActionType) {
  if ((action === 'approve' || action === 'reject') && filters.status === 'PENDING') {
    // 审核后条目可能不再匹配当前状态筛选，回到第一页重新加载
    pagination.pageNo = 1
  }
  void loadDistributors()
}

function handleCreated() {
  pagination.pageNo = 1
  void loadDistributors()
}

function revealMobile(row: DistributorSummaryView): Promise<string> {
  return revealDistributorPlainMobile(row.id).then((result) => result.mobile)
}

const columns = computed<TableColumnsType<DistributorSummaryView>>(() => [
  {
    title: '分销商编号',
    dataIndex: 'distributorNo',
    key: 'distributorNo',
    width: 150,
    customRender: ({ text }) => h('span', { class: 'tabular-nums' }, String(text)),
  },
  {
    title: '手机号',
    dataIndex: 'mobileMasked',
    key: 'mobileMasked',
    width: 190,
  },
  {
    title: '昵称',
    dataIndex: 'nickname',
    key: 'nickname',
    width: 120,
    customRender: ({ text }) => (text ? String(text) : '-'),
  },
  {
    title: '邀请码',
    dataIndex: 'inviteCode',
    key: 'inviteCode',
    width: 120,
    customRender: ({ text }) => h('span', { class: 'tabular-nums' }, String(text)),
  },
  {
    title: '分销商等级',
    dataIndex: 'tierId',
    key: 'tierId',
    width: 130,
    customRender: ({ record }) => {
      const name = record.tierId !== null ? tierNameById.value.get(record.tierId) : undefined
      return name ? `${name}（Lv.${record.tierLevel}）` : `Lv.${record.tierLevel}`
    },
  },
  {
    title: '上级分销商 ID',
    dataIndex: 'parentId',
    key: 'parentId',
    width: 120,
    customRender: ({ text }) => h('span', { class: 'tabular-nums' }, Number(text) === 0 ? '根节点' : String(text)),
  },
  {
    title: '层级深度',
    dataIndex: 'depth',
    key: 'depth',
    width: 100,
    customRender: ({ text }) => h('span', { class: 'tabular-nums' }, String(text)),
  },
  {
    title: '直推有效数',
    dataIndex: 'directActiveCount',
    key: 'directActiveCount',
    width: 110,
    customRender: ({ text }) => h('span', { class: 'tabular-nums' }, String(text)),
  },
  {
    title: '状态',
    dataIndex: 'status',
    key: 'status',
    width: 100,
    customRender: ({ record }) => {
      const meta = DISTRIBUTOR_STATUS_META[record.status]
      return h(StatusBadge, { tone: meta.tone, label: meta.label })
    },
  },
  {
    title: '创建时间',
    dataIndex: 'createdAt',
    key: 'createdAt',
    width: 170,
    customRender: ({ text }) => h('span', { class: 'tabular-nums' }, String(text ?? '').replace('T', ' ')),
  },
  {
    title: '操作',
    key: 'actions',
    fixed: 'right',
    width: 420,
  },
])

const approvingId = ref<number | null>(null)

async function handleApprove(record: DistributorSummaryView) {
  if (approvingId.value !== null) return
  approvingId.value = record.id
  try {
    await approveDistributor(record.id)
    message.success('审核通过')
    handleActionSuccess('approve')
  } catch (error) {
    message.error(error instanceof ApiError ? error.message : '审核通过失败，请稍后重试')
  } finally {
    approvingId.value = null
  }
}

function handleRowAction(type: DistributorActionType, record: DistributorSummaryView) {
  openAction(type, record)
}

onMounted(() => {
  void loadTiers()
  void loadDistributors()
})
</script>

<template>
  <div class="distributor-list-page">
    <PageHeader title="分销商列表" subtitle="管理分销商建档、审核、状态治理、调级与移线清退">
      <template #extra>
        <a-button :loading="loading" @click="loadDistributors">
          <template #icon><ReloadOutlined /></template>
          刷新
        </a-button>
        <a-button v-if="canCreate" type="primary" @click="createOpen = true">
          <template #icon><PlusOutlined /></template>
          新建分销商
        </a-button>
      </template>
    </PageHeader>

    <div class="apple-card filter-card">
      <div class="filter-fields">
        <div class="filter-item">
          <span class="filter-label">状态</span>
          <a-select
            v-model:value="filters.status"
            allow-clear
            placeholder="全部状态"
            :options="statusOptions"
            class="filter-select"
          />
        </div>
        <div class="filter-item">
          <span class="filter-label">分销商等级</span>
          <a-select
            v-model:value="filters.tierId"
            allow-clear
            placeholder="全部等级"
            :options="tierOptions"
            class="filter-select"
          />
        </div>
        <div class="filter-item">
          <span class="filter-label">昵称关键词</span>
          <a-input v-model:value="filters.keyword" allow-clear placeholder="模糊匹配昵称" class="filter-input" />
        </div>
        <div class="filter-item">
          <span class="filter-label">分销商编号</span>
          <a-input v-model:value="filters.distributorNo" allow-clear placeholder="精确匹配" class="filter-input" />
        </div>
        <div class="filter-item">
          <span class="filter-label">邀请码</span>
          <a-input v-model:value="filters.inviteCode" allow-clear placeholder="精确匹配" class="filter-input" />
        </div>
        <div class="filter-item">
          <span class="filter-label">手机号</span>
          <a-input v-model:value="filters.mobile" allow-clear placeholder="完整 11 位手机号" class="filter-input" />
        </div>
      </div>
      <div class="filter-actions">
        <a-button type="primary" :loading="loading" @click="handleSearch">查询</a-button>
        <a-button @click="handleReset">重置</a-button>
      </div>
    </div>

    <div class="apple-card table-card">
      <a-table
        class="apple-table"
        row-key="id"
        :columns="columns"
        :data-source="rows"
        :loading="loading"
        :scroll="{ x: 1580 }"
        :pagination="{
          current: pagination.pageNo,
          pageSize: pagination.pageSize,
          total: pagination.total,
          showSizeChanger: true,
          showTotal: (total: number) => `共 ${total} 条`,
        }"
        :locale="{ emptyText: hasActiveFilters() ? '当前筛选条件下无匹配记录' : '暂无数据' }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'mobileMasked'">
            <PiiPlaintextButton :masked-value="record.mobileMasked" :fetcher="() => revealMobile(record)" />
          </template>

          <template v-else-if="column.key === 'actions'">
            <div class="row-actions">
              <a-button type="link" size="small" :loading="detailLoadingId === record.id" @click="handleViewDetail(record)">
                查看详情
              </a-button>

              <template v-if="canAudit && record.status === 'PENDING'">
                <a-popconfirm
                  title="确认审核通过该分销商？"
                  ok-text="审核通过"
                  cancel-text="取消"
                  @confirm="handleApprove(record)"
                >
                  <a-button type="link" size="small" :loading="approvingId === record.id">审核通过</a-button>
                </a-popconfirm>
                <a-button type="link" size="small" danger @click="handleRowAction('reject', record)">驳回</a-button>
              </template>

              <template v-if="canFreeze && record.status === 'ACTIVE'">
                <a-button type="link" size="small" danger @click="handleRowAction('freeze', record)">冻结</a-button>
              </template>
              <template v-if="canFreeze && record.status === 'FROZEN'">
                <a-button type="link" size="small" @click="handleRowAction('unfreeze', record)">解冻</a-button>
              </template>

              <template v-if="canAdjustTier && (record.status === 'ACTIVE' || record.status === 'FROZEN')">
                <a-button type="link" size="small" @click="handleRowAction('adjustTier', record)">调级</a-button>
              </template>

              <template v-if="canFreeze && record.status !== 'TERMINATED'">
                <a-button type="link" size="small" @click="handleRowAction('resetPassword', record)">
                  重置密码
                </a-button>
              </template>

              <template v-if="canReparent && (record.status === 'ACTIVE' || record.status === 'FROZEN')">
                <a-button type="link" size="small" @click="handleRowAction('reparent', record)">移线</a-button>
              </template>

              <template v-if="canTerminate && (record.status === 'ACTIVE' || record.status === 'FROZEN')">
                <a-button type="link" size="small" danger @click="handleRowAction('terminate', record)">清退</a-button>
              </template>
            </div>
          </template>
        </template>
      </a-table>
    </div>

    <DistributorCreateDrawer v-model:open="createOpen" :tiers="tiers" @created="handleCreated" />

    <DistributorActionModals v-model:action="activeAction" :distributor="activeRow" :tiers="tiers" @success="handleActionSuccess" />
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
  color: #6e6e73;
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

.row-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 0;
}

.row-actions :deep(.ant-btn-link) {
  padding: 0 4px;
  height: 24px;
}
</style>
