<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  forceKickoutTenant,
  listTenants,
  resetTenantAdminPassword,
  updateTenantStatus,
  type TenantDetailView,
  type TenantStatus,
} from '@/api/platform'
import { ApiError } from '@/api/http'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import DangerConfirmModal from '@/components/DangerConfirmModal.vue'
import TenantFormDrawer from './components/TenantFormDrawer.vue'
import TenantDetailDrawer from './components/TenantDetailDrawer.vue'
import TenantSettingDrawer from './components/TenantSettingDrawer.vue'
import type { EntityId } from '@/api/types'

const query = reactive({
  pageNo: 1,
  pageSize: 20,
  keyword: '',
  status: undefined as TenantStatus | undefined,
})

const rows = ref<TenantDetailView[]>([])
const total = ref(0)
const loading = ref(false)

const statusOptions = [
  { label: '启用', value: 'ACTIVE' },
  { label: '停用', value: 'SUSPENDED' },
]

async function loadList() {
  loading.value = true
  try {
    const result = await listTenants({
      pageNo: query.pageNo,
      pageSize: query.pageSize,
      keyword: query.keyword.trim() || undefined,
      status: query.status,
    })
    rows.value = result.items
    total.value = result.total
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '加载租户列表失败')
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

function formatTime(value: string | null | undefined): string {
  if (!value) return '-'
  return value.replace('T', ' ').slice(0, 19)
}

function statusTone(status: TenantStatus): 'success' | 'warning' {
  return status === 'ACTIVE' ? 'success' : 'warning'
}

function statusLabel(status: TenantStatus): string {
  return status === 'ACTIVE' ? '启用' : '停用'
}

/** 新建 / 编辑抽屉 */
const formOpen = ref(false)
const formMode = ref<'create' | 'edit'>('create')
const editingTenant = ref<TenantDetailView | null>(null)

function openCreate() {
  formMode.value = 'create'
  editingTenant.value = null
  formOpen.value = true
}

function openEdit(tenant: TenantDetailView) {
  formMode.value = 'edit'
  editingTenant.value = tenant
  formOpen.value = true
}

/** 详情抽屉 */
const detailOpen = ref(false)
const detailTenantId = ref<EntityId | null>(null)

function openDetail(tenant: TenantDetailView) {
  detailTenantId.value = tenant.id
  detailOpen.value = true
}

/** 业务配置快照抽屉 */
const settingOpen = ref(false)
const settingTenant = ref<TenantDetailView | null>(null)

function openSetting(tenant: TenantDetailView) {
  settingTenant.value = tenant
  settingOpen.value = true
}

/** 启停状态二次确认 */
function handleToggleStatus(tenant: TenantDetailView) {
  const targetStatus: TenantStatus = tenant.status === 'ACTIVE' ? 'SUSPENDED' : 'ACTIVE'
  const actionText = targetStatus === 'ACTIVE' ? '启用' : '停用'
  void ElMessageBox.confirm(
    targetStatus === 'SUSPENDED'
      ? `停用后租户「${tenant.tenantName}」下所有账号将无法登录，确认继续？`
      : `启用后租户「${tenant.tenantName}」下账号将恢复正常登录，确认继续？`,
    `确认${actionText}租户？`,
    {
      confirmButtonText: `确认${actionText}`,
      cancelButtonText: '取消',
      type: 'warning',
      confirmButtonClass: targetStatus === 'SUSPENDED' ? 'el-button--danger' : undefined,
      beforeClose: async (action, instance, done) => {
        if (action !== 'confirm') {
          done()
          return
        }
        instance.confirmButtonLoading = true
        try {
          const updated = await updateTenantStatus(tenant.id, { status: targetStatus })
          ElMessage.success(`租户「${updated.tenantName}」已${actionText}`)
          await loadList()
          done()
        } catch (error) {
          instance.confirmButtonLoading = false
          ElMessage.error(error instanceof ApiError ? error.message : `${actionText}租户失败`)
        }
      },
    },
  ).catch(() => undefined)
}

/** 重置租户管理员密码弹窗 */
const resetOpen = ref(false)
const resetSubmitting = ref(false)
const resetTarget = ref<TenantDetailView | null>(null)
const resetForm = reactive({
  userId: '',
  newPassword: '',
})

function openResetPassword(tenant: TenantDetailView) {
  resetTarget.value = tenant
  resetForm.userId = ''
  resetForm.newPassword = ''
  resetOpen.value = true
}

async function handleResetPassword() {
  if (!resetTarget.value) return
  const userIdText = resetForm.userId.trim()
  if (!/^\d+$/.test(userIdText)) {
    ElMessage.warning('请输入有效的管理员用户 ID（正整数）')
    return
  }
  const userId = Number.parseInt(userIdText, 10)
  if (!Number.isSafeInteger(userId) || userId < 1) {
    ElMessage.warning('请输入有效的管理员用户 ID（正整数）')
    return
  }
  if (!resetForm.newPassword) {
    ElMessage.warning('请输入新密码')
    return
  }
  resetSubmitting.value = true
  try {
    await resetTenantAdminPassword(resetTarget.value.id, userId, { newPassword: resetForm.newPassword })
    resetOpen.value = false
    ElMessage.success(
      `租户「${resetTarget.value.tenantName}」管理员（用户 ID：${userId}）密码已重置，该管理员原会话已被强制下线`,
    )
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '重置管理员密码失败')
  } finally {
    resetSubmitting.value = false
  }
}

/** 强制踢出全部在线会话 */
const kickoutOpen = ref(false)
const kickoutSubmitting = ref(false)
const kickoutTarget = ref<TenantDetailView | null>(null)

function openKickout(tenant: TenantDetailView) {
  kickoutTarget.value = tenant
  kickoutOpen.value = true
}

async function handleKickoutConfirm() {
  if (!kickoutTarget.value) return
  kickoutSubmitting.value = true
  try {
    const result = await forceKickoutTenant(kickoutTarget.value.id)
    kickoutOpen.value = false
    ElMessage.success(`已强制踢出租户「${kickoutTarget.value.tenantName}」下 ${result.kickedCount} 个账号的在线会话`)
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '强制踢出失败')
  } finally {
    kickoutSubmitting.value = false
  }
}

onMounted(() => {
  void loadList()
})
</script>

<template>
  <div class="tenant-list-page">
    <PageHeader title="租户管理" subtitle="管理租户生命周期、业务配置快照与跨租户运维操作">
      <template #extra>
        <el-button type="primary" @click="openCreate">新建租户</el-button>
      </template>
    </PageHeader>

    <div class="apple-card">
      <div class="filter-bar">
        <el-input
          v-model="query.keyword"
          placeholder="搜索租户编码 / 名称"
          clearable
          style="width: 240px"
          @keydown.enter="handleSearch"
        />
        <el-select
          v-model="query.status"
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
        <el-button type="primary" @click="handleSearch">查询</el-button>
        <el-button @click="handleReset">重置</el-button>
      </div>

      <el-table
        class="apple-table"
        row-key="id"
        :data="rows"
        v-loading="loading"
        style="width: 100%"
      >
        <el-table-column prop="id" label="租户 ID" width="100">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.id }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="tenantCode" label="租户编码" width="160">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.tenantCode }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="tenantName" label="租户名称" width="180" />
        <el-table-column prop="status" label="状态" width="90">
          <template #default="{ row }">
            <StatusBadge :tone="statusTone(row.status)" :label="statusLabel(row.status)" />
          </template>
        </el-table-column>
        <el-table-column prop="contactName" label="联系人" width="110" />
        <el-table-column prop="contactPhoneMasked" label="联系人手机号" width="140">
          <template #default="{ row }">
            <span class="tabular-nums">{{ row.contactPhoneMasked || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="创建时间" width="170">
          <template #default="{ row }">
            <span class="tabular-nums">{{ formatTime(row.createdAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="300" fixed="right" align="right">
          <template #default="{ row }">
            <div class="row-actions">
              <el-button link size="small" @click="openDetail(row)">详情</el-button>
              <el-button link size="small" @click="openEdit(row)">编辑</el-button>
              <el-button link size="small" @click="openSetting(row)">业务配置</el-button>
              <el-button link size="small" @click="openResetPassword(row)">重置密码</el-button>
              <el-button
                link
                size="small"
                :danger="row.status === 'ACTIVE'"
                @click="handleToggleStatus(row)"
              >
                {{ row.status === 'ACTIVE' ? '停用' : '启用' }}
              </el-button>
              <el-button link size="small" danger @click="openKickout(row)">强制踢出</el-button>
            </div>
          </template>
        </el-table-column>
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

    <TenantFormDrawer
      v-model:open="formOpen"
      :mode="formMode"
      :tenant="editingTenant"
      @created="loadList"
      @updated="loadList"
    />

    <TenantDetailDrawer
      v-model:open="detailOpen"
      :tenant-id="detailTenantId"
      @edit="openEdit"
      @setting="openSetting"
    />

    <TenantSettingDrawer v-model:open="settingOpen" :tenant="settingTenant" />

    <el-dialog
      v-model="resetOpen"
      title="重置租户管理员密码"
      :width="480"
      :close-on-click-modal="false"
    >
      <el-form label-position="top" :model="resetForm" @submit.prevent="handleResetPassword">
        <el-form-item label="目标租户">
          <el-input :model-value="resetTarget?.tenantName ?? ''" disabled />
        </el-form-item>
        <el-form-item label="管理员用户 ID" required>
          <el-input v-model="resetForm.userId" placeholder="请输入目标管理员的用户 ID" />
        </el-form-item>
        <el-form-item label="新密码" required>
          <el-input
            v-model="resetForm.newPassword"
            type="password"
            show-password
            placeholder="请输入新密码"
            autocomplete="new-password"
          />
        </el-form-item>
        <div class="modal-hint">重置成功后该管理员原在线会话将被强制下线，请通过安全渠道告知新密码。</div>
      </el-form>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="resetOpen = false">取消</el-button>
          <el-button type="primary" :loading="resetSubmitting" @click="handleResetPassword">确认重置</el-button>
        </div>
      </template>
    </el-dialog>

    <DangerConfirmModal
      v-model:open="kickoutOpen"
      title="强制踢出全部在线会话"
      :warning="`该操作将立即注销租户「${kickoutTarget?.tenantName ?? ''}」下所有账号的在线会话，用户需重新登录，影响面覆盖该租户全部在线用户。`"
      :summary="[
        { label: '租户 ID', value: kickoutTarget?.id ?? '-' },
        { label: '租户编码', value: kickoutTarget?.tenantCode ?? '-' },
        { label: '租户名称', value: kickoutTarget?.tenantName ?? '-' },
        { label: '风险等级', value: '高风险 · 不可逆', tone: 'danger' },
      ]"
      require-reason
      require-acknowledge
      reason-label="操作原因"
      reason-placeholder="请填写强制踢出的原因（如：安全事件处置、账号泄露应急）"
      confirm-text="确认强制踢出"
      :confirm-loading="kickoutSubmitting"
      @confirm="handleKickoutConfirm"
    />
  </div>
</template>

<style scoped>
.tenant-list-page {
  display: flex;
  flex-direction: column;
}

.filter-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 16px;
}

.row-actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 2px;
}

.table-pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}

.modal-hint {
  color: var(--apple-text-secondary);
  font-size: 12px;
  line-height: 18px;
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
</style>
