<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { Modal, message, type TableColumnsType } from 'ant-design-vue'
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
    message.error(error instanceof ApiError ? error.message : '加载租户列表失败')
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

const columns: TableColumnsType<TenantDetailView> = [
  { title: '租户 ID', dataIndex: 'id', key: 'id', width: 100 },
  { title: '租户编码', dataIndex: 'tenantCode', key: 'tenantCode', width: 160 },
  { title: '租户名称', dataIndex: 'tenantName', key: 'tenantName', width: 180 },
  { title: '状态', dataIndex: 'status', key: 'status', width: 90 },
  { title: '联系人', dataIndex: 'contactName', key: 'contactName', width: 110 },
  { title: '联系人手机号', dataIndex: 'contactPhoneMasked', key: 'contactPhoneMasked', width: 140 },
  { title: '创建时间', dataIndex: 'createdAt', key: 'createdAt', width: 170 },
  { title: '操作', key: 'actions', width: 300, fixed: 'right' },
]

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
  Modal.confirm({
    title: `确认${actionText}租户？`,
    content:
      targetStatus === 'SUSPENDED'
        ? `停用后租户「${tenant.tenantName}」下所有账号将无法登录，确认继续？`
        : `启用后租户「${tenant.tenantName}」下账号将恢复正常登录，确认继续？`,
    okText: `确认${actionText}`,
    okType: targetStatus === 'SUSPENDED' ? 'danger' : 'primary',
    cancelText: '取消',
    async onOk() {
      try {
        const updated = await updateTenantStatus(tenant.id, { status: targetStatus })
        message.success(`租户「${updated.tenantName}」已${actionText}`)
        await loadList()
      } catch (error) {
        message.error(error instanceof ApiError ? error.message : `${actionText}租户失败`)
      }
    },
  })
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
    message.warning('请输入有效的管理员用户 ID（正整数）')
    return
  }
  const userId = Number.parseInt(userIdText, 10)
  if (!Number.isSafeInteger(userId) || userId < 1) {
    message.warning('请输入有效的管理员用户 ID（正整数）')
    return
  }
  if (!resetForm.newPassword) {
    message.warning('请输入新密码')
    return
  }
  resetSubmitting.value = true
  try {
    await resetTenantAdminPassword(resetTarget.value.id, userId, { newPassword: resetForm.newPassword })
    resetOpen.value = false
    message.success(
      `租户「${resetTarget.value.tenantName}」管理员（用户 ID：${userId}）密码已重置，该管理员原会话已被强制下线`,
    )
  } catch (error) {
    message.error(error instanceof ApiError ? error.message : '重置管理员密码失败')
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
    message.success(`已强制踢出租户「${kickoutTarget.value.tenantName}」下 ${result.kickedCount} 个账号的在线会话`)
  } catch (error) {
    message.error(error instanceof ApiError ? error.message : '强制踢出失败')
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
        <a-button type="primary" @click="openCreate">新建租户</a-button>
      </template>
    </PageHeader>

    <div class="apple-card">
      <div class="filter-bar">
        <a-input
          v-model:value="query.keyword"
          placeholder="搜索租户编码 / 名称"
          allow-clear
          style="width: 240px"
          @press-enter="handleSearch"
        />
        <a-select
          v-model:value="query.status"
          placeholder="全部状态"
          allow-clear
          :options="statusOptions"
          style="width: 140px"
        />
        <a-button type="primary" @click="handleSearch">查询</a-button>
        <a-button @click="handleReset">重置</a-button>
      </div>

      <a-table
        class="apple-table"
        row-key="id"
        :columns="columns"
        :data-source="rows"
        :loading="loading"
        :pagination="{
          current: query.pageNo,
          pageSize: query.pageSize,
          total,
          showSizeChanger: true,
          showTotal: (t: number) => `共 ${t} 条`,
          onChange: handlePageChange,
        }"
        :scroll="{ x: 1300 }"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'id'">
            <span class="tabular-nums">{{ record.id }}</span>
          </template>
          <template v-else-if="column.key === 'tenantCode'">
            <span class="tabular-nums">{{ record.tenantCode }}</span>
          </template>
          <template v-else-if="column.key === 'status'">
            <StatusBadge :tone="statusTone(record.status)" :label="statusLabel(record.status)" />
          </template>
          <template v-else-if="column.key === 'contactPhoneMasked'">
            <span class="tabular-nums">{{ record.contactPhoneMasked || '-' }}</span>
          </template>
          <template v-else-if="column.key === 'createdAt'">
            <span class="tabular-nums">{{ formatTime(record.createdAt) }}</span>
          </template>
          <template v-else-if="column.key === 'actions'">
            <div class="row-actions">
              <a-button type="link" size="small" @click="openDetail(record)">详情</a-button>
              <a-button type="link" size="small" @click="openEdit(record)">编辑</a-button>
              <a-button type="link" size="small" @click="openSetting(record)">业务配置</a-button>
              <a-button type="link" size="small" @click="openResetPassword(record)">重置密码</a-button>
              <a-button
                type="link"
                size="small"
                :danger="record.status === 'ACTIVE'"
                @click="handleToggleStatus(record)"
              >
                {{ record.status === 'ACTIVE' ? '停用' : '启用' }}
              </a-button>
              <a-button type="link" size="small" danger @click="openKickout(record)">强制踢出</a-button>
            </div>
          </template>
        </template>
      </a-table>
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

    <a-modal
      v-model:open="resetOpen"
      title="重置租户管理员密码"
      :width="480"
      :mask-closable="false"
      :confirm-loading="resetSubmitting"
      ok-text="确认重置"
      cancel-text="取消"
      @ok="handleResetPassword"
    >
      <a-form layout="vertical" :model="resetForm" @submit.prevent="handleResetPassword">
        <a-form-item label="目标租户">
          <a-input :value="resetTarget?.tenantName ?? ''" disabled />
        </a-form-item>
        <a-form-item label="管理员用户 ID" required>
          <a-input v-model:value="resetForm.userId" placeholder="请输入目标管理员的用户 ID" />
        </a-form-item>
        <a-form-item label="新密码" required>
          <a-input-password
            v-model:value="resetForm.newPassword"
            placeholder="请输入新密码"
            autocomplete="new-password"
          />
        </a-form-item>
        <div class="modal-hint">重置成功后该管理员原在线会话将被强制下线，请通过安全渠道告知新密码。</div>
      </a-form>
    </a-modal>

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
  gap: 2px;
}

.modal-hint {
  color: var(--apple-text-secondary);
  font-size: 12px;
  line-height: 18px;
}
</style>
