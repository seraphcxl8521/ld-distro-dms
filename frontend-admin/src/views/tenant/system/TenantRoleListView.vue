<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Plus, Refresh } from '@element-plus/icons-vue'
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

async function loadPermissions() {
  try {
    permissions.value = await listPermissionCatalog()
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '加载权限点目录失败')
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

function handlePageChange(page: number) {
  pageNo.value = page
  void loadRoles()
}

function handleSizeChange(size: number) {
  pageSize.value = size
  pageNo.value = 1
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
    ElMessage.success('角色已删除')
    deleteOpen.value = false
    // 当前页删空时回退一页
    if (rows.value.length === 1 && pageNo.value > 1) {
      pageNo.value -= 1
    }
    void loadRoles()
  } catch (error) {
    ElMessage.error(error instanceof ApiError ? error.message : '删除角色失败，请稍后重试')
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
        <el-button v-if="canWrite" type="primary" @click="handleCreate">
          <el-icon><Plus /></el-icon>
          新增角色
        </el-button>
      </template>
    </PageHeader>

    <div class="apple-card">
      <div class="filter-bar">
        <el-input
          v-model="keyword"
          placeholder="搜索角色编码 / 角色名称"
          clearable
          style="width: 260px"
          @keydown.enter="handleSearch"
        />
        <el-button type="primary" :loading="loading" @click="handleSearch">查询</el-button>
        <el-button @click="handleReset">
          <el-icon><Refresh /></el-icon>
          重置
        </el-button>
      </div>

      <el-alert v-if="loadError" type="error" show-icon :closable="false" :title="loadError" class="load-error">
        <div class="alert-action-row">
          <el-button size="small" @click="loadRoles">重试</el-button>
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
          <el-table-column prop="roleCode" label="角色编码" width="200">
            <template #default="{ row }">
              <span class="role-code tabular-nums">{{ row.roleCode }}</span>
              <StatusBadge v-if="row.roleCode === BUILT_IN_ADMIN" tone="info" label="内置" class="built-in-badge" />
            </template>
          </el-table-column>
          <el-table-column prop="roleName" label="角色名称" width="180" />
          <el-table-column prop="permissionCodes" label="权限点">
            <template #default="{ row }">
              <div class="permission-tags">
                <el-tag v-for="code in row.permissionCodes" :key="code" :title="code">
                  {{ permissionLabel(code) }}
                </el-tag>
                <span v-if="row.permissionCodes.length === 0" class="empty-text">未配置权限点</span>
              </div>
            </template>
          </el-table-column>
          <el-table-column prop="updatedAt" label="更新时间" width="180">
            <template #default="{ row }">
              <span class="tabular-nums">{{ formatDateTime(row.updatedAt) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="160" fixed="right" align="right">
            <template #default="{ row }">
              <div v-if="canWrite" class="row-actions">
                <el-button link type="primary" size="small" @click="handleEdit(row)">编辑</el-button>
                <el-button
                  v-if="row.roleCode !== BUILT_IN_ADMIN"
                  link
                  type="danger"
                  size="small"
                  @click="handleDeleteClick(row)"
                >
                  删除
                </el-button>
              </div>
              <span v-else class="empty-text">-</span>
            </template>
          </el-table-column>
          <template #empty>
            <el-empty :description="appliedKeyword ? '当前筛选条件下无匹配记录' : '暂无角色'">
              <el-button v-if="appliedKeyword" size="small" @click="handleReset">重置筛选</el-button>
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

.permission-tags :deep(.el-tag) {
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
</style>
