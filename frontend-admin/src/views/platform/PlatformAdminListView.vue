<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Plus, Refresh, Search } from '@element-plus/icons-vue'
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
    ElMessage.error(error instanceof ApiError ? error.message : '加载平台管理员列表失败，请稍后重试')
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

function handlePageChange(page: number, pageSize: number) {
  query.pageNo = page
  query.pageSize = pageSize
  void loadList()
}

function handleCurrentChange(page: number) {
  handlePageChange(page, query.pageSize)
}

function handleSizeChange(size: number) {
  handlePageChange(1, size)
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
      ElMessage.success('平台管理员已删除')
    } else {
      const nextStatus: AccountStatus = target.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
      await updatePlatformAdminStatus(target.id, nextStatus)
      ElMessage.success(nextStatus === 'ACTIVE' ? '账号已启用' : '账号已禁用')
    }
    confirmState.open = false
    await loadList()
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '操作失败，请稍后重试')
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
      <el-input
        v-model="query.keyword"
        class="filter-keyword"
        placeholder="按用户名搜索"
        clearable
        :prefix-icon="Search"
        @keydown.enter="handleSearch"
      />
      <el-select v-model="statusFilter" class="filter-status" @change="handleSearch">
        <el-option
          v-for="option in statusOptions"
          :key="option.value"
          :label="option.label"
          :value="option.value"
        />
      </el-select>
      <el-button type="primary" :icon="Search" @click="handleSearch">查询</el-button>
      <el-button :icon="Refresh" @click="handleReset">重置</el-button>
      <div class="filter-spacer" />
      <el-button type="primary" :icon="Plus" @click="createOpen = true">
        新增平台超管
      </el-button>
    </div>

    <div class="apple-card table-card">
      <el-table
        class="apple-table"
        row-key="id"
        :data="items"
        v-loading="loading"
        style="width: 100%"
      >
        <el-table-column prop="id" label="ID" width="80">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.id }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="username" label="用户名" width="180">
          <template #default="{ row }">
            <span>{{ row.username }}</span>
            <el-tag v-if="isSelf(row)" class="self-tag" size="small">当前账号</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="mobileMasked" label="手机号" width="160">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.mobileMasked || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="100">
          <template #default="{ row }">
            <StatusBadge
              :tone="row.status === 'ACTIVE' ? 'success' : 'neutral'"
              :label="row.status === 'ACTIVE' ? '启用' : '禁用'"
            />
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="创建时间" width="180">
          <template #default="{ row }">
            <span class="tabular-nums muted">{{ formatTime(row.createdAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="180" align="right">
          <template #default="{ row }">
            <el-button
              link
              size="small"
              :disabled="isSelf(row)"
              @click="openConfirm('status', row as PlatformAdminView)"
            >
              {{ row.status === 'ACTIVE' ? '禁用' : '启用' }}
            </el-button>
            <el-button
              link
              size="small"
              danger
              :disabled="isSelf(row)"
              @click="openConfirm('delete', row as PlatformAdminView)"
            >
              删除
            </el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty :description="hasFilter ? '当前筛选条件下无匹配记录' : '暂无数据'">
            <el-button v-if="hasFilter" size="small" @click="handleReset">重置筛选</el-button>
          </el-empty>
        </template>
      </el-table>

      <el-pagination
        class="table-pagination"
        :current-page="query.pageNo"
        :page-size="query.pageSize"
        :total="total"
        :page-sizes="[10, 20, 50, 100]"
        layout="total, sizes, prev, pager, next"
        @current-change="handleCurrentChange"
        @size-change="handleSizeChange"
      />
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

.table-pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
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
