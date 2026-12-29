<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { message } from 'ant-design-vue'
import { PlusOutlined, ReloadOutlined } from '@ant-design/icons-vue'
import { ApiError } from '@/api/http'
import {
  decryptTenantUserMobile,
  listTenantRoles,
  listTenantUsers,
  resetTenantUserPassword,
  softDeleteTenantUser,
  updateTenantUserStatus,
  type TenantRoleView,
  type TenantUserStatus,
  type TenantUserView,
} from '@/api/iam'
import { hasPermission } from '@/utils/permission'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import PiiPlaintextButton from '@/components/PiiPlaintextButton.vue'
import DangerConfirmModal from '@/components/DangerConfirmModal.vue'
import TenantUserFormDrawer from './components/TenantUserFormDrawer.vue'

const STATUS_LABEL: Record<TenantUserStatus, string> = {
  ACTIVE: '启用',
  DISABLED: '禁用',
}

const tenantAuth = useTenantAuthStore()
const canWrite = computed(() => hasPermission(tenantAuth.permissions, 'iam:user:write'))

const loading = ref(false)
const rows = ref<TenantUserView[]>([])
const total = ref(0)
const pageNo = ref(1)
const pageSize = ref(20)
const keyword = ref('')
const statusFilter = ref<TenantUserStatus | undefined>(undefined)
const appliedKeyword = ref('')
const appliedStatus = ref<TenantUserStatus | undefined>(undefined)
const loadError = ref('')

const columns = [
  { title: '账号', dataIndex: 'username', key: 'username', width: 160 },
  { title: '手机号', dataIndex: 'mobileMasked', key: 'mobile', width: 240 },
  { title: '角色', dataIndex: 'roles', key: 'roles', width: 220 },
  { title: '状态', dataIndex: 'status', key: 'status', width: 100 },
  { title: '创建时间', dataIndex: 'createdAt', key: 'createdAt', width: 170 },
  { title: '操作', key: 'actions', width: 240, fixed: 'right' as const },
]

const statusOptions = [
  { label: '全部状态', value: '' },
  { label: '启用', value: 'ACTIVE' },
  { label: '禁用', value: 'DISABLED' },
]

async function loadUsers() {
  loading.value = true
  loadError.value = ''
  try {
    const result = await listTenantUsers({
      pageNo: pageNo.value,
      pageSize: pageSize.value,
      keyword: appliedKeyword.value || undefined,
      status: appliedStatus.value,
    })
    rows.value = result.items
    total.value = result.total
  } catch (error) {
    loadError.value = error instanceof ApiError ? error.message : '加载租户运营账号失败'
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  appliedKeyword.value = keyword.value.trim()
  appliedStatus.value = statusFilter.value || undefined
  pageNo.value = 1
  void loadUsers()
}

function handleReset() {
  keyword.value = ''
  statusFilter.value = undefined
  appliedKeyword.value = ''
  appliedStatus.value = undefined
  pageNo.value = 1
  void loadUsers()
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pageNo.value = pagination.current ?? 1
  pageSize.value = pagination.pageSize ?? 20
  void loadUsers()
}

function formatDateTime(value: string | null | undefined): string {
  if (!value) return '-'
  return value.replace('T', ' ').slice(0, 19)
}

// 角色下拉数据：与列表并行加载，失败时在抽屉内提示
const roleOptions = ref<TenantRoleView[]>([])
const rolesError = ref('')

async function loadRoles() {
  rolesError.value = ''
  try {
    // 后端单页上限 100，角色数量通常在个位数
    const result = await listTenantRoles({ pageNo: 1, pageSize: 100 })
    roleOptions.value = result.items
  } catch (error) {
    rolesError.value = error instanceof ApiError ? error.message : '加载角色列表失败'
  }
}

// 新增 / 编辑抽屉
const drawerOpen = ref(false)
const editingUser = ref<TenantUserView | null>(null)

function handleCreate() {
  editingUser.value = null
  drawerOpen.value = true
}

function handleEdit(user: TenantUserView) {
  editingUser.value = user
  drawerOpen.value = true
}

function handleSaved() {
  void loadUsers()
}

// 启停 / 软删除二次确认
const dangerOpen = ref(false)
const dangerMode = ref<'delete' | 'toggle'>('toggle')
const dangerTarget = ref<TenantUserView | null>(null)
const dangerLoading = ref(false)

const dangerTitle = computed(() => (dangerMode.value === 'delete' ? '删除租户运营账号' : dangerTarget.value?.status === 'ACTIVE' ? '禁用租户运营账号' : '启用租户运营账号'))

const dangerWarning = computed(() => {
  const username = dangerTarget.value?.username ?? ''
  if (dangerMode.value === 'delete') {
    return `删除后租户运营账号「${username}」将被软删除并立即退出登录，操作不可撤销。`
  }
  return dangerTarget.value?.status === 'ACTIVE'
    ? `禁用后租户运营账号「${username}」将被立即踢出登录并无法再次登录。`
    : `启用后租户运营账号「${username}」将恢复登录能力。`
})

const dangerSummary = computed(() =>
  dangerTarget.value
    ? [
        { label: '账号', value: dangerTarget.value.username },
        { label: '当前状态', value: STATUS_LABEL[dangerTarget.value.status] },
        { label: '已分配角色', value: dangerTarget.value.roles.map((role) => role.roleName).join('、') || '无' },
      ]
    : [],
)

function openToggle(user: TenantUserView) {
  dangerMode.value = 'toggle'
  dangerTarget.value = user
  dangerOpen.value = true
}

function openDelete(user: TenantUserView) {
  dangerMode.value = 'delete'
  dangerTarget.value = user
  dangerOpen.value = true
}

async function handleDangerConfirm() {
  const target = dangerTarget.value
  if (!target) return
  dangerLoading.value = true
  try {
    if (dangerMode.value === 'delete') {
      await softDeleteTenantUser(target.id)
      message.success('租户运营账号已删除')
      if (rows.value.length === 1 && pageNo.value > 1) {
        pageNo.value -= 1
      }
    } else {
      const nextStatus: TenantUserStatus = target.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
      await updateTenantUserStatus(target.id, nextStatus)
      message.success(nextStatus === 'DISABLED' ? '租户运营账号已禁用' : '租户运营账号已启用')
    }
    dangerOpen.value = false
    void loadUsers()
  } catch (error) {
    message.error(error instanceof ApiError ? error.message : '操作失败，请稍后重试')
  } finally {
    dangerLoading.value = false
  }
}

// 重置密码弹窗
const resetOpen = ref(false)
const resetTarget = ref<TenantUserView | null>(null)
const resetSubmitting = ref(false)
const resetForm = reactive({ newPassword: '', confirmPassword: '' })

function openReset(user: TenantUserView) {
  resetTarget.value = user
  resetForm.newPassword = ''
  resetForm.confirmPassword = ''
  resetOpen.value = true
}

function handleResetCancel() {
  resetForm.newPassword = ''
  resetForm.confirmPassword = ''
}

async function handleResetSubmit() {
  const target = resetTarget.value
  if (!target) return
  const { newPassword, confirmPassword } = resetForm
  if (newPassword.length < 8 || newPassword.length > 64) {
    message.warning('新密码长度须为 8~64 位')
    return
  }
  if (!/[A-Za-z]/.test(newPassword) || !/\d/.test(newPassword)) {
    message.warning('新密码必须同时包含字母和数字')
    return
  }
  if (newPassword !== confirmPassword) {
    message.warning('两次输入的密码不一致')
    return
  }
  resetSubmitting.value = true
  try {
    await resetTenantUserPassword(target.id, newPassword)
    message.success('密码已重置，该账号已被要求重新登录')
    resetOpen.value = false
    handleResetCancel()
  } catch (error) {
    message.error(error instanceof ApiError ? error.message : '重置密码失败，请稍后重试')
  } finally {
    resetSubmitting.value = false
  }
}

onMounted(() => {
  void loadRoles()
  void loadUsers()
})
</script>

<template>
  <div class="user-list-page">
    <PageHeader title="租户运营账号" subtitle="管理本租户运营账号、角色分配与登录状态">
      <template #extra>
        <a-button v-if="canWrite" type="primary" @click="handleCreate">
          <template #icon><PlusOutlined /></template>
          新增租户运营账号
        </a-button>
      </template>
    </PageHeader>

    <div class="apple-card">
      <div class="filter-bar">
        <a-input
          v-model:value="keyword"
          placeholder="搜索账号 / 手机号"
          allow-clear
          style="width: 240px"
          @press-enter="handleSearch"
        />
        <a-select
          v-model:value="statusFilter"
          :options="statusOptions"
          style="width: 140px"
        />
        <a-button type="primary" :loading="loading" @click="handleSearch">查询</a-button>
        <a-button @click="handleReset">
          <template #icon><ReloadOutlined /></template>
          重置
        </a-button>
      </div>

      <a-alert v-if="loadError" type="error" show-icon :message="loadError" class="load-error">
        <template #action>
          <a-button size="small" @click="loadUsers">重试</a-button>
        </template>
      </a-alert>

      <div class="apple-table">
        <a-table
          row-key="id"
          :columns="columns"
          :data-source="rows"
          :loading="loading"
          :pagination="{
            current: pageNo,
            pageSize,
            total,
            showSizeChanger: true,
            showTotal: (t: number) => `共 ${t} 条`,
          }"
          :scroll="{ x: 1120 }"
          @change="handleTableChange"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'mobile'">
              <PiiPlaintextButton
                v-if="record.mobileMasked"
                :masked-value="record.mobileMasked"
                :fetcher="() => decryptTenantUserMobile(record.id)"
              />
              <span v-else class="empty-text">未填写</span>
            </template>
            <template v-else-if="column.key === 'roles'">
              <div class="role-tags">
                <a-tag v-for="role in record.roles" :key="role.id">{{ role.roleName }}</a-tag>
                <span v-if="record.roles.length === 0" class="empty-text">未分配角色</span>
              </div>
            </template>
            <template v-else-if="column.key === 'status'">
              <StatusBadge
                :tone="record.status === 'ACTIVE' ? 'success' : 'neutral'"
                :label="STATUS_LABEL[record.status as TenantUserStatus]"
              />
            </template>
            <template v-else-if="column.key === 'createdAt'">
              <span class="tabular-nums">{{ formatDateTime(record.createdAt) }}</span>
            </template>
            <template v-else-if="column.key === 'actions'">
              <a-space v-if="canWrite" :size="0">
                <a-button type="link" size="small" @click="handleEdit(record)">编辑</a-button>
                <a-button type="link" size="small" @click="openReset(record)">重置密码</a-button>
                <a-button type="link" size="small" @click="openToggle(record)">
                  {{ record.status === 'ACTIVE' ? '禁用' : '启用' }}
                </a-button>
                <a-button type="link" size="small" danger @click="openDelete(record)">删除</a-button>
              </a-space>
              <span v-else class="empty-text">-</span>
            </template>
          </template>
          <template #emptyText>
            <a-empty :description="appliedKeyword || appliedStatus ? '当前筛选条件下无匹配记录' : '暂无租户运营账号'">
              <a-button v-if="appliedKeyword || appliedStatus" size="small" @click="handleReset">重置筛选</a-button>
            </a-empty>
          </template>
        </a-table>
      </div>
    </div>

    <TenantUserFormDrawer
      v-model:open="drawerOpen"
      :roles="roleOptions"
      :roles-error="rolesError"
      :user="editingUser"
      @saved="handleSaved"
    />

    <DangerConfirmModal
      v-model:open="dangerOpen"
      :title="dangerTitle"
      :summary="dangerSummary"
      :warning="dangerWarning"
      :require-reason="false"
      :require-acknowledge="dangerMode === 'delete'"
      :confirm-text="dangerMode === 'delete' ? '确认删除' : '确认'"
      :confirm-loading="dangerLoading"
      @confirm="handleDangerConfirm"
    />

    <a-modal
      v-model:open="resetOpen"
      title="重置密码"
      :confirm-loading="resetSubmitting"
      ok-text="确认重置"
      cancel-text="取消"
      :mask-closable="false"
      @ok="handleResetSubmit"
      @cancel="handleResetCancel"
    >
      <a-alert
        type="warning"
        show-icon
        :message="`重置后租户运营账号「${resetTarget?.username ?? ''}」将被踢出登录，需使用新密码重新登录。`"
        class="reset-tip"
      />
      <a-form layout="vertical" :model="resetForm" @submit.prevent="handleResetSubmit">
        <a-form-item label="新密码" required extra="长度 8~64 位，须同时包含字母和数字">
          <a-input-password
            v-model:value="resetForm.newPassword"
            :maxlength="64"
            placeholder="请输入新密码"
            autocomplete="new-password"
          />
        </a-form-item>
        <a-form-item label="确认新密码" required>
          <a-input-password
            v-model:value="resetForm.confirmPassword"
            :maxlength="64"
            placeholder="请再次输入新密码"
            autocomplete="new-password"
          />
        </a-form-item>
      </a-form>
    </a-modal>
  </div>
</template>

<style scoped>
.filter-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}

.load-error {
  margin-bottom: 12px;
}

.role-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.role-tags :deep(.ant-tag) {
  margin-inline-end: 0;
  border-radius: var(--apple-radius-tag);
  font-size: 12px;
}

.empty-text {
  color: var(--apple-text-tertiary);
  font-size: 12px;
}

.reset-tip {
  margin-bottom: 12px;
}
</style>
