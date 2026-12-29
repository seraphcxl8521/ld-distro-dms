<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { message } from 'ant-design-vue'
import { PlusOutlined, ReloadOutlined } from '@ant-design/icons-vue'
import { ApiError } from '@/api/http'
import {
  listPermissionCatalog,
  listTenantRoles,
  softDeleteTenantRole,
  type PermissionItemView,
  type TenantRoleView,
} from '@/api/iam'
import { hasPermission } from '@/utils/permission'
import { useTenantAuthStore } from '@/stores/tenantAuth'
import PageHeader from '@/components/PageHeader.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import DangerConfirmModal from '@/components/DangerConfirmModal.vue'
import TenantRoleFormDrawer from './components/TenantRoleFormDrawer.vue'

const BUILT_IN_ADMIN = 'TENANT_ADMIN'

const tenantAuth = useTenantAuthStore()
const canWrite = computed(() => hasPermission(tenantAuth.permissions, 'iam:role:write'))

const loading = ref(false)
const rows = ref<TenantRoleView[]>([])
const total = ref(0)
const pageNo = ref(1)
const pageSize = ref(20)
const keyword = ref('')
const appliedKeyword = ref('')
const loadError = ref('')

const permissions = ref<PermissionItemView[]>([])
const permissionNameByCode = computed(() => {
  const map = new Map<string, string>()
  for (const item of permissions.value) {
    map.set(item.code, item.displayName)
  }
  return map
})

const columns = [
  { title: '角色编码', dataIndex: 'roleCode', key: 'roleCode', width: 200 },
  { title: '角色名称', dataIndex: 'roleName', key: 'roleName', width: 180 },
  { title: '权限点', dataIndex: 'permissionCodes', key: 'permissionCodes' },
  { title: '更新时间', dataIndex: 'updatedAt', key: 'updatedAt', width: 180 },
  { title: '操作', key: 'actions', width: 160, fixed: 'right' as const },
]

async function loadPermissions() {
  try {
    permissions.value = await listPermissionCatalog()
  } catch (error) {
    message.error(error instanceof ApiError ? error.message : '加载权限点目录失败')
  }
}

async function loadRoles() {
  loading.value = true
  loadError.value = ''
  try {
    const result = await listTenantRoles({
      pageNo: pageNo.value,
      pageSize: pageSize.value,
      keyword: appliedKeyword.value || undefined,
    })
    rows.value = result.items
    total.value = result.total
  } catch (error) {
    loadError.value = error instanceof ApiError ? error.message : '加载角色列表失败'
    rows.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  appliedKeyword.value = keyword.value.trim()
  pageNo.value = 1
  void loadRoles()
}

function handleReset() {
  keyword.value = ''
  appliedKeyword.value = ''
  pageNo.value = 1
  void loadRoles()
}

function handleTableChange(pagination: { current?: number; pageSize?: number }) {
  pageNo.value = pagination.current ?? 1
  pageSize.value = pagination.pageSize ?? 20
  void loadRoles()
}

function formatDateTime(value: string | null | undefined): string {
  if (!value) return '-'
  return value.replace('T', ' ').slice(0, 19)
}

function permissionLabel(code: string): string {
  return permissionNameByCode.value.get(code) ?? code
}

const drawerOpen = ref(false)
const editingRole = ref<TenantRoleView | null>(null)

function handleCreate() {
  editingRole.value = null
  drawerOpen.value = true
}

function handleEdit(role: TenantRoleView) {
  editingRole.value = role
  drawerOpen.value = true
}

function handleSaved() {
  void loadRoles()
}

const deleteOpen = ref(false)
const deletingRole = ref<TenantRoleView | null>(null)
const deleting = ref(false)

const deleteSummary = computed(() =>
  deletingRole.value
    ? [
        { label: '角色编码', value: deletingRole.value.roleCode },
        { label: '角色名称', value: deletingRole.value.roleName },
        { label: '已绑定权限点', value: deletingRole.value.permissionCodes.length },
      ]
    : [],
)

function handleDeleteClick(role: TenantRoleView) {
  deletingRole.value = role
  deleteOpen.value = true
}

async function handleDeleteConfirm() {
  if (!deletingRole.value) return
  deleting.value = true
  try {
    await softDeleteTenantRole(deletingRole.value.id)
    message.success('角色已删除')
    deleteOpen.value = false
    // 当前页删空时回退一页
    if (rows.value.length === 1 && pageNo.value > 1) {
      pageNo.value -= 1
    }
    void loadRoles()
  } catch (error) {
    message.error(error instanceof ApiError ? error.message : '删除角色失败，请稍后重试')
  } finally {
    deleting.value = false
  }
}

onMounted(() => {
  void loadPermissions()
  void loadRoles()
})
</script>

<template>
  <div class="role-list-page">
    <PageHeader title="角色与权限" subtitle="管理租户运营账号的角色及其权限点">
      <template #extra>
        <a-button v-if="canWrite" type="primary" @click="handleCreate">
          <template #icon><PlusOutlined /></template>
          新增角色
        </a-button>
      </template>
    </PageHeader>

    <div class="apple-card">
      <div class="filter-bar">
        <a-input
          v-model:value="keyword"
          placeholder="搜索角色编码 / 角色名称"
          allow-clear
          style="width: 260px"
          @press-enter="handleSearch"
        />
        <a-button type="primary" :loading="loading" @click="handleSearch">查询</a-button>
        <a-button @click="handleReset">
          <template #icon><ReloadOutlined /></template>
          重置
        </a-button>
      </div>

      <a-alert v-if="loadError" type="error" show-icon :message="loadError" class="load-error">
        <template #action>
          <a-button size="small" @click="loadRoles">重试</a-button>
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
          :scroll="{ x: 960 }"
          @change="handleTableChange"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'roleCode'">
              <span class="role-code tabular-nums">{{ record.roleCode }}</span>
              <StatusBadge v-if="record.roleCode === BUILT_IN_ADMIN" tone="info" label="内置" class="built-in-badge" />
            </template>
            <template v-else-if="column.key === 'permissionCodes'">
              <div class="permission-tags">
                <a-tag v-for="code in record.permissionCodes" :key="code" :title="code">
                  {{ permissionLabel(code) }}
                </a-tag>
                <span v-if="record.permissionCodes.length === 0" class="empty-text">未配置权限点</span>
              </div>
            </template>
            <template v-else-if="column.key === 'updatedAt'">
              <span class="tabular-nums">{{ formatDateTime(record.updatedAt) }}</span>
            </template>
            <template v-else-if="column.key === 'actions'">
              <a-space v-if="canWrite">
                <a-button type="link" size="small" @click="handleEdit(record)">编辑</a-button>
                <a-button
                  v-if="record.roleCode !== BUILT_IN_ADMIN"
                  type="link"
                  size="small"
                  danger
                  @click="handleDeleteClick(record)"
                >
                  删除
                </a-button>
              </a-space>
              <span v-else class="empty-text">-</span>
            </template>
          </template>
          <template #emptyText>
            <a-empty :description="appliedKeyword ? '当前筛选条件下无匹配记录' : '暂无角色'">
              <a-button v-if="appliedKeyword" size="small" @click="handleReset">重置筛选</a-button>
            </a-empty>
          </template>
        </a-table>
      </div>
    </div>

    <TenantRoleFormDrawer
      v-model:open="drawerOpen"
      :permissions="permissions"
      :owned-permissions="tenantAuth.permissions"
      :role="editingRole"
      @saved="handleSaved"
    />

    <DangerConfirmModal
      v-model:open="deleteOpen"
      title="删除角色"
      :summary="deleteSummary"
      warning="删除角色后，所有绑定该角色的租户运营账号将失去由该角色授予的权限点，且操作不可撤销。"
      :require-acknowledge="true"
      :confirm-text="deleting ? '删除中…' : '确认删除'"
      :confirm-loading="deleting"
      @confirm="handleDeleteConfirm"
    />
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

.role-code {
  font-variant-numeric: tabular-nums;
}

.built-in-badge {
  margin-left: 6px;
}

.permission-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.permission-tags :deep(.ant-tag) {
  margin-inline-end: 0;
  border-radius: var(--apple-radius-tag);
  font-size: 12px;
}

.empty-text {
  color: var(--apple-text-tertiary);
  font-size: 12px;
}
</style>
