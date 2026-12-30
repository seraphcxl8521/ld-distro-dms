<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Plus, Refresh } from '@element-plus/icons-vue'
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

const statusOptions = [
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

function handlePageChange(page: number) {
  pageNo.value = page
  void loadUsers()
}

function handleSizeChange(size: number) {
  pageSize.value = size
  pageNo.value = 1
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
      ElMessage.success('租户运营账号已删除')
      if (rows.value.length === 1 && pageNo.value > 1) {
        pageNo.value -= 1
      }
    } else {
      const nextStatus: TenantUserStatus = target.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
      await updateTenantUserStatus(target.id, nextStatus)
      ElMessage.success(nextStatus === 'DISABLED' ? '租户运营账号已禁用' : '租户运营账号已启用')
    }
    dangerOpen.value = false
    void loadUsers()
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '操作失败，请稍后重试')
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
    ElMessage.warning('新密码长度须为 8~64 位')
    return
  }
  if (!/[A-Za-z]/.test(newPassword) || !/\d/.test(newPassword)) {
    ElMessage.warning('新密码必须同时包含字母和数字')
    return
  }
  if (newPassword !== confirmPassword) {
    ElMessage.warning('两次输入的密码不一致')
    return
  }
  resetSubmitting.value = true
  try {
    await resetTenantUserPassword(target.id, newPassword)
    ElMessage.success('密码已重置，该账号已被要求重新登录')
    resetOpen.value = false
    handleResetCancel()
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '重置密码失败，请稍后重试')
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
        <el-button v-if="canWrite" type="primary" @click="handleCreate">
          <el-icon><Plus /></el-icon>
          新增租户运营账号
        </el-button>
      </template>
    </PageHeader>

    <div class="apple-card">
      <div class="filter-bar">
        <el-input
          v-model="keyword"
          placeholder="搜索账号 / 手机号"
          clearable
          style="width: 240px"
          @keydown.enter="handleSearch"
        />
        <el-select
          v-model="statusFilter"
          placeholder="全部状态"
          clearable
          style="width: 140px"
        >
          <el-option
            v-for="option in statusOptions"
            :key="option.value"
            :label="option.label"
            :value="option.value"
          />
        </el-select>
        <el-button type="primary" :loading="loading" @click="handleSearch">查询</el-button>
        <el-button @click="handleReset">
          <el-icon><Refresh /></el-icon>
          重置
        </el-button>
      </div>

      <el-alert v-if="loadError" type="error" show-icon :closable="false" :title="loadError" class="load-error">
        <div class="alert-action-row">
          <el-button size="small" @click="loadUsers">重试</el-button>
        </div>
      </el-alert>

      <div class="apple-table">
        <el-table
          v-loading="loading"
          class="apple-table"
          row-key="id"
          :data="rows"
          style="width: 100%"
        >
          <el-table-column prop="username" label="账号" width="160" />
          <el-table-column prop="mobileMasked" label="手机号" width="240">
            <template #default="{ row }">
              <PiiPlaintextButton
                v-if="row.mobileMasked"
                :masked-value="row.mobileMasked"
                :fetcher="() => decryptTenantUserMobile(row.id)"
              />
              <span v-else class="empty-text">未填写</span>
            </template>
          </el-table-column>
          <el-table-column prop="roles" label="角色" width="220">
            <template #default="{ row }">
              <div class="role-tags">
                <el-tag v-for="role in row.roles" :key="role.id">{{ role.roleName }}</el-tag>
                <span v-if="row.roles.length === 0" class="empty-text">未分配角色</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column prop="status" label="状态" width="100">
            <template #default="{ row }">
              <StatusBadge
                :tone="row.status === 'ACTIVE' ? 'success' : 'neutral'"
                :label="STATUS_LABEL[row.status as TenantUserStatus]"
              />
            </template>
          </el-table-column>
          <el-table-column prop="createdAt" label="创建时间" width="170">
            <template #default="{ row }">
              <span class="tabular-nums">{{ formatDateTime(row.createdAt) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="240" fixed="right" align="right">
            <template #default="{ row }">
              <div v-if="canWrite" class="row-actions">
                <el-button link type="primary" size="small" @click="handleEdit(row)">编辑</el-button>
                <el-button link type="primary" size="small" @click="openReset(row)">重置密码</el-button>
                <el-button link type="primary" size="small" @click="openToggle(row)">
                  {{ row.status === 'ACTIVE' ? '禁用' : '启用' }}
                </el-button>
                <el-button link type="danger" size="small" @click="openDelete(row)">删除</el-button>
              </div>
              <span v-else class="empty-text">-</span>
            </template>
          </el-table-column>
          <template #empty>
            <el-empty :description="appliedKeyword || appliedStatus ? '当前筛选条件下无匹配记录' : '暂无租户运营账号'">
              <el-button v-if="appliedKeyword || appliedStatus" size="small" @click="handleReset">重置筛选</el-button>
            </el-empty>
          </template>
        </el-table>
      </div>

      <el-pagination
        class="table-pagination"
        :current-page="pageNo"
        :page-size="pageSize"
        :total="total"
        :page-sizes="[10, 20, 50, 100]"
        layout="total, sizes, prev, pager, next"
        @current-change="handlePageChange"
        @size-change="handleSizeChange"
      />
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

    <el-dialog
      v-model="resetOpen"
      title="重置密码"
      width="480px"
      :close-on-click-modal="false"
      @close="handleResetCancel"
    >
      <el-alert
        type="warning"
        show-icon
        :closable="false"
        :title="`重置后租户运营账号「${resetTarget?.username ?? ''}」将被踢出登录，需使用新密码重新登录。`"
        class="reset-tip"
      />
      <el-form label-position="top" :model="resetForm" @submit.prevent="handleResetSubmit">
        <el-form-item label="新密码" required>
          <el-input
            v-model="resetForm.newPassword"
            type="password"
            show-password
            :maxlength="64"
            placeholder="请输入新密码"
            autocomplete="new-password"
          />
          <div class="form-extra">长度 8~64 位，须同时包含字母和数字</div>
        </el-form-item>
        <el-form-item label="确认新密码" required>
          <el-input
            v-model="resetForm.confirmPassword"
            type="password"
            show-password
            :maxlength="64"
            placeholder="请再次输入新密码"
            autocomplete="new-password"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="resetOpen = false">取消</el-button>
        <el-button type="primary" :loading="resetSubmitting" @click="handleResetSubmit">确认重置</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.filter-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}

.load-error {
  margin-bottom: 12px;
}

.alert-action-row {
  margin-top: 8px;
}

.role-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.role-tags :deep(.el-tag) {
  margin-inline-end: 0;
  border-radius: var(--apple-radius-tag);
  font-size: 12px;
}

.row-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
}

.row-actions :deep(.el-button.is-link) {
  height: 24px;
  padding: 0 4px;
}

.empty-text {
  color: var(--apple-text-tertiary);
  font-size: 12px;
}

.table-pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}

.reset-tip {
  margin-bottom: 12px;
}

.form-extra {
  width: 100%;
  margin-top: 4px;
  color: var(--apple-text-tertiary);
  font-size: 12px;
  line-height: 18px;
}
</style>
