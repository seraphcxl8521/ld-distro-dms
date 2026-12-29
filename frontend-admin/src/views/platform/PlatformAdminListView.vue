<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { message } from 'ant-design-vue'
import { PlusOutlined, ReloadOutlined, SearchOutlined } from '@ant-design/icons-vue'
import type { AccountStatus, PlatformAdminView } from '@/api/auth'
import { ApiError } from '@/api/http'
import {
  deletePlatformAdmin,
  fetchPlatformAdmins,
  updatePlatformAdminStatus,
} from '@/api/platformAdmin'
import { usePlatformAuthStore } from '@/stores/platformAuth'
import DangerConfirmModal from '@/components/DangerConfirmModal.vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import PlatformAdminCreateDrawer from './components/PlatformAdminCreateDrawer.vue'

const auth = usePlatformAuthStore()

const loading = ref(false)
const items = ref<PlatformAdminView[]>([])
const total = ref(0)

const query = reactive<{ pageNo: number; pageSize: number; keyword: string; status: AccountStatus | undefined }>({
  pageNo: 1,
  pageSize: 20,
  keyword: '',
  status: undefined,
})

const createOpen = ref(false)

const statusOptions = [
  { label: '全部状态', value: 'ALL' },
  { label: '启用', value: 'ACTIVE' },
  { label: '禁用', value: 'DISABLED' },
]

/** 状态筛选下拉值：ALL 表示不过滤 */
const statusFilter = computed({
  get: () => query.status ?? 'ALL',
  set: (value: string) => {
    query.status = value === 'ALL' ? undefined : (value as AccountStatus)
  },
})

const hasFilter = computed(() => Boolean(query.keyword.trim()) || query.status !== undefined)

const pagination = computed(() => ({
  current: query.pageNo,
  pageSize: query.pageSize,
  total: total.value,
  showSizeChanger: true,
  pageSizeOptions: ['10', '20', '50', '100'],
  showTotal: (value: number) => `共 ${value} 条`,
}))

const columns = [
  { title: 'ID', dataIndex: 'id', key: 'id', width: 80 },
  { title: '用户名', dataIndex: 'username', key: 'username', width: 180 },
  { title: '手机号', dataIndex: 'mobileMasked', key: 'mobileMasked', width: 160 },
  { title: '状态', dataIndex: 'status', key: 'status', width: 100 },
  { title: '创建时间', dataIndex: 'createdAt', key: 'createdAt', width: 180 },
  { title: '操作', key: 'actions', width: 180 },
]

async function loadList() {
  loading.value = true
  try {
    const keyword = query.keyword.trim()
    const result = await fetchPlatformAdmins({
      pageNo: query.pageNo,
      pageSize: query.pageSize,
      keyword: keyword || undefined,
      status: query.status,
    })
    items.value = result.items
    total.value = result.total
  } catch (error) {
    message.error(error instanceof ApiError ? error.message : '加载平台管理员列表失败，请稍后重试')
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  query.pageNo = 1
  void loadList()
}

function handleReset() {
  query.keyword = ''
  query.status = undefined
  query.pageNo = 1
  void loadList()
}

function handleTableChange(next: { current?: number; pageSize?: number }) {
  query.pageNo = next.current ?? 1
  query.pageSize = next.pageSize ?? query.pageSize
  void loadList()
}

function isSelf(record: PlatformAdminView): boolean {
  return auth.admin?.id === record.id
}

/** 二次确认目标：状态切换或软删除 */
const confirmState = reactive<{
  open: boolean
  action: 'status' | 'delete' | null
  target: PlatformAdminView | null
  submitting: boolean
}>({
  open: false,
  action: null,
  target: null,
  submitting: false,
})

const confirmTitle = computed(() => {
  if (confirmState.action === 'delete') return '确认删除平台管理员'
  return confirmState.target?.status === 'ACTIVE' ? '确认禁用平台管理员' : '确认启用平台管理员'
})

const confirmWarning = computed(() => {
  if (confirmState.action === 'delete') {
    return '删除后该账号将无法登录，且不可恢复，请谨慎操作。'
  }
  if (confirmState.target?.status === 'ACTIVE') {
    return '禁用后该账号将被立即踢出在线会话并无法登录。'
  }
  return '启用后该账号可重新登录平台管理端。'
})

const confirmText = computed(() => {
  if (confirmState.action === 'delete') return '确认删除'
  return confirmState.target?.status === 'ACTIVE' ? '确认禁用' : '确认启用'
})

const confirmSummary = computed(() => {
  const target = confirmState.target
  if (!target) return []
  return [
    { label: '用户名', value: target.username },
    { label: '手机号', value: target.mobileMasked || '未填写' },
    { label: '当前状态', value: target.status === 'ACTIVE' ? '启用' : '禁用' },
  ]
})

function openConfirm(action: 'status' | 'delete', record: PlatformAdminView) {
  confirmState.action = action
  confirmState.target = record
  confirmState.open = true
}

async function handleConfirm() {
  const target = confirmState.target
  if (!target || !confirmState.action) return
  confirmState.submitting = true
  try {
    if (confirmState.action === 'delete') {
      await deletePlatformAdmin(target.id)
      message.success('平台管理员已删除')
    } else {
      const nextStatus: AccountStatus = target.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
      await updatePlatformAdminStatus(target.id, nextStatus)
      message.success(nextStatus === 'ACTIVE' ? '账号已启用' : '账号已禁用')
    }
    confirmState.open = false
    await loadList()
  } catch (error) {
    message.error(error instanceof ApiError ? error.message : '操作失败，请稍后重试')
  } finally {
    confirmState.submitting = false
  }
}

function formatTime(value: string | null | undefined): string {
  if (!value) return '-'
  return value.replace('T', ' ')
}

onMounted(loadList)
</script>

<template>
  <div class="platform-admins">
    <PageHeader title="平台管理员" subtitle="管理平台超级管理员账号，支持新增、启停与软删除。" />

    <div class="apple-card filter-card">
      <a-input
        v-model:value="query.keyword"
        class="filter-keyword"
        placeholder="按用户名搜索"
        allow-clear
        @press-enter="handleSearch"
      >
        <template #prefix><SearchOutlined /></template>
      </a-input>
      <a-select v-model:value="statusFilter" class="filter-status" :options="statusOptions" @change="handleSearch" />
      <a-button type="primary" @click="handleSearch">
        <SearchOutlined />
        查询
      </a-button>
      <a-button @click="handleReset">
        <ReloadOutlined />
        重置
      </a-button>
      <div class="filter-spacer" />
      <a-button type="primary" @click="createOpen = true">
        <PlusOutlined />
        新增平台超管
      </a-button>
    </div>

    <div class="apple-card table-card">
      <a-table
        class="apple-table"
        row-key="id"
        :columns="columns"
        :data-source="items"
        :loading="loading"
        :pagination="pagination"
        :scroll="{ x: 900 }"
        @change="handleTableChange"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'id'">
            <span class="tabular-nums">{{ record.id }}</span>
          </template>
          <template v-else-if="column.key === 'username'">
            <span>{{ record.username }}</span>
            <a-tag v-if="isSelf(record)" class="self-tag">当前账号</a-tag>
          </template>
          <template v-else-if="column.key === 'mobileMasked'">
            <span class="tabular-nums">{{ record.mobileMasked || '-' }}</span>
          </template>
          <template v-else-if="column.key === 'status'">
            <StatusBadge
              :tone="record.status === 'ACTIVE' ? 'success' : 'neutral'"
              :label="record.status === 'ACTIVE' ? '启用' : '禁用'"
            />
          </template>
          <template v-else-if="column.key === 'createdAt'">
            <span class="tabular-nums muted">{{ formatTime(record.createdAt) }}</span>
          </template>
          <template v-else-if="column.key === 'actions'">
            <a-button
              type="link"
              size="small"
              :disabled="isSelf(record)"
              @click="openConfirm('status', record as PlatformAdminView)"
            >
              {{ record.status === 'ACTIVE' ? '禁用' : '启用' }}
            </a-button>
            <a-button
              type="link"
              size="small"
              danger
              :disabled="isSelf(record)"
              @click="openConfirm('delete', record as PlatformAdminView)"
            >
              删除
            </a-button>
          </template>
        </template>
        <template #emptyText>
          <a-empty :description="hasFilter ? '当前筛选条件下无匹配记录' : '暂无数据'">
            <a-button v-if="hasFilter" size="small" @click="handleReset">重置筛选</a-button>
          </a-empty>
        </template>
      </a-table>
    </div>

    <PlatformAdminCreateDrawer v-model:open="createOpen" :on-success="loadList" />

    <DangerConfirmModal
      v-model:open="confirmState.open"
      :title="confirmTitle"
      :summary="confirmSummary"
      :warning="confirmWarning"
      :confirm-loading="confirmState.submitting"
      :confirm-text="confirmText"
      :require-acknowledge="confirmState.action === 'delete'"
      :reason-placeholder="confirmState.action === 'delete' ? '请输入删除原因' : '请输入启停原因'"
      @confirm="handleConfirm"
      @cancel="confirmState.action = null"
    />
  </div>
</template>

<style scoped>
.platform-admins {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.filter-card {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.filter-keyword {
  width: 240px;
}

.filter-status {
  width: 140px;
}

.filter-spacer {
  flex: 1;
}

.table-card {
  padding: 12px 16px 16px;
}

.self-tag {
  margin-left: 6px;
  border-color: rgba(0, 113, 227, 0.2);
  color: var(--apple-primary);
  background: rgba(0, 113, 227, 0.08);
}

.muted {
  color: var(--apple-text-secondary);
}
</style>
